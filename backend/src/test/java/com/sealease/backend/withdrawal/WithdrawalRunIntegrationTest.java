package com.sealease.backend.withdrawal;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.support.BankAccountUploads;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.InvestorFixtures;
import com.sealease.backend.support.OfferingFixtures;
import com.sealease.backend.support.TestApi;
import com.sealease.backend.support.TestApi.Account;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Withdrawal runs: an admin withdraws every eligible investor's rent and referral balances into a bank sheet and a
 * cash sheet, finance pays them and uploads the completed sheets.
 */
@IntegrationTest
class WithdrawalRunIntegrationTest {

	private static final String RUNS = "/api/v1/admin/withdrawal-runs/";
	private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private TestApi api;
	private InvestorFixtures investors;
	private Account finance;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		investors = new InvestorFixtures(mvc, jdbc, api);
		// Generating withdrawals is for super admins (V6); finance works the tasks the runs make.
		finance = api.staff("SUPER_ADMIN", "FINANCE");
	}

	@Test
	void adminsDoNotGenerateWithdrawals() throws Exception {
		Account admin = api.staff("ADMIN");
		mvc.perform(post("/api/v1/admin/withdrawal-runs").param("kind", "RENT").header(HttpHeaders.AUTHORIZATION, admin.bearer()))
			.andExpect(status().isForbidden());
	}

	@Test
	void investorsDoNotRequestWithdrawalsAndSeeHowTheyArePaid() throws Exception {
		Account investor = investors.approvedInvestor();
		mvc.perform(post("/api/v1/withdrawals").header(HttpHeaders.AUTHORIZATION, investor.bearer())
				.header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"100\"}"))
			.andExpect(status().is4xxClientError());
		mvc.perform(get("/api/v1/withdrawals/policy").header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.minimumAmount").isNumber())
			.andExpect(jsonPath("$.rentWithdrawalDay").doesNotExist())
			.andExpect(jsonPath("$.officeAddress").isNotEmpty());
		// The one-by-one cash withdrawal at the office is gone.
		mvc.perform(post("/api/v1/admin/withdrawals/office").header(HttpHeaders.AUTHORIZATION, finance.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"%s\",\"balance\":\"RENT_CASH\"}".formatted(investor.id())))
			.andExpect(status().is4xxClientError());
	}

	@Test
	void rentAndReferralRunsMakeFinanceTasksThatFinanceMarksPaidOrFailed() throws Exception {
		// Runs are for network investors. Alice: rent paid by bank and referral by bank.
		Account alice = withBank("Alice Run");
		investors.enrolInNetwork(alice);
		credit(alice, "1000.50", "RENT_BANK");
		credit(alice, "250", "REFERRAL");
		// Bob, a network investor, chose cash: all his returns and referral go on the cash sheets.
		Account bob = withBank("Bob Run");
		investors.enrolInNetwork(bob);
		chooseMode(bob, "OFFICE_CASH");
		credit(bob, "700", "RENT_CASH");
		credit(bob, "300", "REFERRAL");
		credit(bob, "900", "RENT_BANK");
		// Bea is paid by bank; her transfer will fail.
		Account bea = withBank("Bea Run");
		investors.enrolInNetwork(bea);
		credit(bea, "900", "RENT_BANK");
		// Carol chose bank but no longer has a verified primary account: left out of the bank sheet, with the reason.
		Account carol = withBank("Carol Run");
		investors.enrolInNetwork(carol);
		chooseMode(carol, "BANK_TRANSFER");
		jdbc.update("UPDATE bank_accounts SET is_primary = false WHERE user_id = ?", carol.id());
		credit(carol, "800", "RENT_BANK");
		// Dave's balances come to less than the minimum: they keep growing until a later run.
		Account dave = withBank("Dave Run");
		investors.enrolInNetwork(dave);
		credit(dave, "20", "RENT_BANK");

		run(alice, "RENT").andExpect(status().isForbidden());
		mvc.perform(post("/api/v1/admin/withdrawal-runs").header(HttpHeaders.AUTHORIZATION, finance.bearer()))
			.andExpect(status().isBadRequest());

		// ------------------------------------------------------------------ the rent run
		String rentRun = run(finance, "RENT").andExpect(status().isCreated())
			.andExpect(jsonPath("$.reference").value(org.hamcrest.Matchers.matchesPattern("WR-\\d{5}")))
			.andExpect(jsonPath("$.kind").value("RENT"))
			.andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
			.andExpect(jsonPath("$.bankBatchReference").doesNotExist())
			.andExpect(jsonPath("$.cashBatchReference").doesNotExist())
			.andReturn().getResponse().getContentAsString();
		rentRun = api.approveRun(rentRun);
		String rentReference = JsonPath.read(rentRun, "$.reference");
		String rentBank = JsonPath.read(rentRun, "$.bankBatchId");
		String rentCash = JsonPath.read(rentRun, "$.cashBatchId");
		assertThat((List<String>) JsonPath.read(rentRun, "$.skipped[?(@.userId == '" + carol.id() + "')].reason"))
			.containsExactly("No verified primary bank account");
		assertThat((List<String>) JsonPath.read(rentRun, "$.skipped[?(@.userId == '" + carol.id() + "')].userCode"))
			.containsExactly(code(carol));
		assertThat((List<Object>) JsonPath.read(rentRun, "$.skipped[?(@.userId == '" + dave.id() + "')]")).isEmpty();
		assertThat(withdrawalCount(dave)).isZero();

		// Only rent moved to "in progress": referral stays in the wallet for its own run.
		summary(alice).andExpect(jsonPath("$.balances[0].amount").value("250.00"))
			.andExpect(jsonPath("$.withdrawalInProgress[0].amount").value("1000.50"))
			.andExpect(jsonPath("$.totalWithdrawn.length()").value(0));
		summary(bob).andExpect(jsonPath("$.withdrawalInProgress[0].amount").value("1600.00"));
		summary(bea).andExpect(jsonPath("$.withdrawalInProgress[0].amount").value("900.00"));
		assertThat(jdbc.queryForList("SELECT DISTINCT balance FROM withdrawals WHERE batch_id IN (?::uuid, ?::uuid)",
				String.class, rentBank, rentCash)).containsOnly("RENT_BANK", "RENT_CASH");

		// The rent bank sheet: one row per withdrawal, with the account and amount.
		List<List<String>> bankRows = read(download(rentBank, rentReference + "-Returns-Bank.xlsx"));
		assertThat(bankRows.getFirst()).containsExactly("Serial No", "Withdrawal ID", "User Code", "Name", "Account Number",
				"IFSC Code", "Amount", "Status", "UTR", "Remarks");
		List<String> aliceRow = row(bankRows, alice);
		assertThat(aliceRow.get(3)).isEqualTo("Alice Run");
		assertThat(aliceRow.get(5)).isEqualTo("HDFC0001234");
		assertThat(Double.parseDouble(aliceRow.get(6))).isEqualTo(1000.50);
		assertThat(Double.parseDouble(row(bankRows, bea).get(6))).isEqualTo(900.0);
		assertThat(bankRows.stream().map(r -> r.get(2))).doesNotContain(code(bob), code(carol), code(dave));

		// Cash at the office has no sheet: the batch is being paid by hand from the start.
		mvc.perform(get("/api/v1/admin/withdrawal-batches/{id}/file", rentCash).header(HttpHeaders.AUTHORIZATION, finance.bearer()))
			.andExpect(status().isUnprocessableContent());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM withdrawal_batch_files WHERE batch_id = ?::uuid", Integer.class,
				rentCash)).isZero();
		assertThat(jdbc.queryForObject("SELECT status FROM withdrawal_batches WHERE id = ?::uuid", String.class, rentCash))
			.isEqualTo("SENT");
		assertThat(jdbc.queryForList("SELECT status FROM withdrawals WHERE batch_id = ?::uuid", String.class, rentCash))
			.containsOnly("PROCESSING");

		// -------------------------------------------------------------- the referral run
		String referralRun = run(finance, "REFERRAL").andExpect(status().isCreated())
			.andExpect(jsonPath("$.kind").value("REFERRAL"))
			.andReturn().getResponse().getContentAsString();
		referralRun = api.approveRun(referralRun);
		String referralReference = JsonPath.read(referralRun, "$.reference");
		String referralBank = JsonPath.read(referralRun, "$.bankBatchId");
		String referralCash = JsonPath.read(referralRun, "$.cashBatchId");
		assertThat(jdbc.queryForList("SELECT DISTINCT balance FROM withdrawals WHERE batch_id IN (?::uuid, ?::uuid)",
				String.class, referralBank, referralCash)).containsOnly("REFERRAL");
		assertThat(Double.parseDouble(row(read(download(referralBank, referralReference + "-Referral-Bank.xlsx")), alice).get(6)))
			.isEqualTo(250.0);
		assertThat(jdbc.queryForObject("SELECT amount FROM withdrawals WHERE batch_id = ?::uuid AND user_id = ?::uuid",
				java.math.BigDecimal.class, referralCash, bob.id())).isEqualByComparingTo("300");
		summary(alice).andExpect(jsonPath("$.balances[0].amount").value("0.00"))
			.andExpect(jsonPath("$.withdrawalInProgress[0].amount").value("1250.50"));

		// A second rent run while these are in progress leaves those balances alone.
		credit(alice, "600", "RENT_BANK");
		String again = run(finance, "RENT").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		assertThat((List<String>) JsonPath.read(again, "$.skipped[?(@.userId == '" + alice.id() + "')].reason"))
			.contains("A withdrawal is already in progress");

		// ------------------------------------------------------------------ finance tasks
		// Every withdrawal is a task for finance; open bank tasks carry the full account number to pay.
		tasks(investors.approvedInvestor(), "OPEN", rentBank).andExpect(status().isForbidden());
		tasks(finance, "OPEN", rentBank).andExpect(status().isOk())
			.andExpect(jsonPath("$.content[*].userCode").value(org.hamcrest.Matchers.hasItems(code(alice), code(bea))))
			.andExpect(jsonPath("$.content[?(@.userCode == '" + code(alice) + "')].kind").value(org.hamcrest.Matchers.contains("RENT")))
			.andExpect(jsonPath("$.content[?(@.userCode == '" + code(alice) + "')].ifsc")
				.value(org.hamcrest.Matchers.contains("HDFC0001234")))
			.andExpect(jsonPath("$.content[?(@.userCode == '" + code(alice) + "')].accountNumber")
				.value(org.hamcrest.Matchers.contains(org.hamcrest.Matchers.matchesPattern("\\d{12}"))))
			.andExpect(jsonPath("$.content[?(@.userCode == '" + code(alice) + "')].batchReference").isNotEmpty());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'FINANCE_TASKS_VIEWED'", Integer.class))
			.isPositive();
		tasks(finance, "OPEN", rentCash).andExpect(jsonPath("$.content[0].phone").isNotEmpty())
			.andExpect(jsonPath("$.content[0].accountNumber").doesNotExist());

		// Search: by user code (any case), the investor's name, the withdrawal's or the batch's reference.
		String aliceRent = jdbc.queryForObject("SELECT reference FROM withdrawals WHERE id = ?::uuid", String.class,
				task(alice, rentBank));
		search(code(alice).toLowerCase()).andExpect(jsonPath("$.content[*].userCode").value(org.hamcrest.Matchers.everyItem(
				org.hamcrest.Matchers.is(code(alice))))).andExpect(jsonPath("$.totalElements").value(2));
		search("alice run").andExpect(jsonPath("$.content[*].reference").value(org.hamcrest.Matchers.hasItem(aliceRent)));
		search(aliceRent.toLowerCase()).andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].reference").value(aliceRent));
		String rentBankReference = jdbc.queryForObject("SELECT reference FROM withdrawal_batches WHERE id = ?::uuid",
				String.class, rentBank);
		search(rentBankReference).andExpect(jsonPath("$.content[*].batchReference").value(org.hamcrest.Matchers.everyItem(
				org.hamcrest.Matchers.is(rentBankReference))));
		search("no such investor 123").andExpect(jsonPath("$.totalElements").value(0));

		// A failed task needs a reason.
		updateTask(task(bea, rentBank), "FAILED", null, " ").andExpect(status().isBadRequest());

		// Finance pays the rent bank tasks: Alice is paid; Bea's bank transfer failed.
		String utr = "UTR-" + UUID.randomUUID();
		updateTask(task(alice, rentBank), "PAID", utr, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PAID"))
			.andExpect(jsonPath("$.payoutReference").value(utr))
			.andExpect(jsonPath("$.accountNumber").value(org.hamcrest.Matchers.startsWith("••••")));
		updateTask(task(bea, rentBank), "FAILED", null, "Account closed").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("FAILED"));
		// Done once: it cannot be updated again.
		updateTask(task(alice, rentBank), "PAID", utr, null).andExpect(status().is4xxClientError());
		summary(alice).andExpect(jsonPath("$.totalWithdrawn[0].amount").value("1000.50"))
			.andExpect(jsonPath("$.withdrawalInProgress[0].amount").value("250.00"));
		// Then the referral bank task: her referral too. A bank reference already recorded for another withdrawal (in
		// any case) is refused: one transfer is not evidence for two payouts.
		updateTask(task(alice, referralBank), "PAID", utr.toLowerCase(), null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("already recorded")));
		updateTask(task(alice, referralBank), "PAID", "UTR-" + UUID.randomUUID(), null).andExpect(status().isOk());
		summary(alice).andExpect(jsonPath("$.totalWithdrawn[0].amount").value("1250.50"))
			.andExpect(jsonPath("$.withdrawalInProgress.length()").value(0));
		tasks(finance, "DONE", rentBank)
			.andExpect(jsonPath("$.content[*].userCode").value(org.hamcrest.Matchers.hasItems(code(alice), code(bea))));
		// The failed transfer is held, with a ticket, until finance resolves it.
		String beasBank = task(bea, rentBank);
		mvc.perform(get("/api/v1/admin/withdrawals/{id}", beasBank).header(HttpHeaders.AUTHORIZATION, finance.bearer()))
			.andExpect(jsonPath("$.withdrawal.status").value("FAILED"))
			.andExpect(jsonPath("$.withdrawal.ticketId").exists());

		// Cash: Bob collects his rent and his referral at the office, each task marked collected with its receipt.
		List<String> rentTasks = jdbc.queryForList("SELECT id::text FROM withdrawals WHERE user_id = ?::uuid AND batch_id = ?::uuid",
				String.class, bob.id(), rentCash);
		assertThat(rentTasks).hasSize(2);
		for (String rentTask : rentTasks) {
			updateTask(rentTask, "PAID", "Receipt 501", null).andExpect(status().isOk());
		}
		updateTask(task(bob, referralCash), "PAID", "Receipt 502", null).andExpect(status().isOk());
		assertThat(jdbc.queryForList("SELECT status || ' ' || coalesce(payout_reference, '') FROM withdrawals "
				+ "WHERE user_id = ?::uuid AND batch_id IN (?::uuid, ?::uuid) ORDER BY payout_reference", String.class, bob.id(),
				rentCash, referralCash)).containsExactly("PAID Receipt 501", "PAID Receipt 501", "PAID Receipt 502");
		summary(bob).andExpect(jsonPath("$.totalWithdrawn[0].amount").value("1900.00"))
			.andExpect(jsonPath("$.withdrawalInProgress.length()").value(0));

		// Bea's failed transfer goes back to her balance.
		mvc.perform(post("/api/v1/admin/withdrawals/{id}/resolve", beasBank).header(HttpHeaders.AUTHORIZATION, finance.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"RETURNED\",\"note\":\"Please update your bank details.\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RETURNED"));
		summary(bea).andExpect(jsonPath("$.withdrawalInProgress.length()").value(0));

		mvc.perform(get("/api/v1/admin/withdrawal-runs").header(HttpHeaders.AUTHORIZATION, finance.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.reference == '" + rentReference + "')].kind").value(org.hamcrest.Matchers.contains("RENT")))
			.andExpect(jsonPath("$[?(@.reference == '" + referralReference + "')].kind")
				.value(org.hamcrest.Matchers.contains("REFERRAL")));
		assertLedgerBalanced();
	}

	@Test
	void aRunIsPaidOnlyOnceSomeoneElseApprovesIt() throws Exception {
		Account maker = api.staff("HO_FINANCE_EXECUTIVE");
		Account approver = api.staff("HO_FINANCE_MANAGER");
		Account payee = withBank("Pia Payee");
		investors.enrolInNetwork(payee);
		credit(payee, "6500", "RENT_BANK");
		String run = JsonPath.read(run(maker, "RENT").andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(), "$.id");
		String id = jdbc.queryForObject("SELECT id::text FROM withdrawals WHERE user_id = ?", String.class, payee.id());

		// The money is held, but there is nothing to pay yet, and the withdrawal is not decided on its own.
		summary(payee).andExpect(jsonPath("$.withdrawalInProgress[0].amount").value("6500.00"));
		assertThat(statusOf(id)).isEqualTo("PENDING_APPROVAL");
		mvc.perform(post("/api/v1/admin/finance-tasks/{id}/take", id).header(HttpHeaders.AUTHORIZATION, maker.bearer()))
			.andExpect(status().isNotFound());
		decide(approver, "/api/v1/admin/withdrawals/" + id + "/approve").andExpect(status().isConflict());
		decide(approver, "/api/v1/admin/withdrawals/" + id + "/reject").andExpect(status().isConflict());
		decide(payee, "/api/v1/withdrawals/" + id + "/cancel").andExpect(status().is4xxClientError());

		// Whoever made it cannot approve it, not even holding the permission; nor can the database be told so.
		decide(maker, RUNS + run + "/approve").andExpect(status().isForbidden());
		Account both = api.staff("SUPER_ADMIN");
		jdbc.update("UPDATE withdrawal_runs SET triggered_by = ? WHERE id = ?::uuid", both.id(), run);
		decide(both, RUNS + run + "/approve").andExpect(status().isForbidden());
		decide(both, RUNS + run + "/reject").andExpect(status().isForbidden());
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
				"UPDATE withdrawal_runs SET decided_by = triggered_by, decided_at = now(), status = 'REJECTED', decision_reason = 'x' "
						+ "WHERE id = ?::uuid", run)).hasMessageContaining("withdrawal_runs_separation_chk");

		// The approver sees who it pays.
		mvc.perform(get(RUNS + run).header(HttpHeaders.AUTHORIZATION, approver.bearer())).andExpect(status().isOk())
			.andExpect(jsonPath("$.run.status").value("PENDING_APPROVAL"))
			.andExpect(jsonPath("$.withdrawals[?(@.id == '" + id + "')].investorCode").value(org.hamcrest.Matchers.contains(code(payee))))
			.andExpect(jsonPath("$.withdrawals[?(@.id == '" + id + "')].amount.amount").value(org.hamcrest.Matchers.contains("6500.00")));

		// An investor who can no longer be paid stops the approval.
		jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", payee.id());
		decide(approver, RUNS + run + "/approve").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString(code(payee))));
		jdbc.update("UPDATE users SET status = 'ACTIVE' WHERE id = ?", payee.id());

		decide(approver, RUNS + run + "/approve").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.bankBatchReference").exists())
			.andExpect(jsonPath("$.decidedBy").value(approver.id().toString()));
		assertThat(statusOf(id)).isEqualTo("PROCESSING");
		decide(approver, RUNS + run + "/approve").andExpect(status().isConflict());
		decide(approver, RUNS + run + "/reject").andExpect(status().isConflict());
		// Whoever approved it pays none of it.
		jdbc.update("UPDATE withdrawals SET first_approved_by = ? WHERE id = ?::uuid", finance.id(), id);
		decide(finance, "/api/v1/admin/finance-tasks/" + id + "/take").andExpect(status().isForbidden());
		decide(maker, "/api/v1/admin/finance-tasks/" + id + "/take").andExpect(status().isOk());
		updateTask(maker, id, "PAID", "UTR-" + UUID.randomUUID(), null).andExpect(status().isOk());
		assertLedgerBalanced();
	}

	@Test
	void aRejectedRunPutsTheMoneyBack() throws Exception {
		Account payee = withBank("Rae Returned");
		investors.enrolInNetwork(payee);
		credit(payee, "1000", "RENT_BANK");
		String run = JsonPath.read(run(finance, "RENT").andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(), "$.id");
		Account approver = api.staff("HO_FINANCE_MANAGER");
		mvc.perform(post(RUNS + run + "/reject").header(HttpHeaders.AUTHORIZATION, approver.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\" \"}")).andExpect(status().isBadRequest());

		decide(approver, RUNS + run + "/reject").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REJECTED")).andExpect(jsonPath("$.decisionReason").value("Not this time"));

		summary(payee).andExpect(jsonPath("$.balances[0].amount").value("1000.00"))
			.andExpect(jsonPath("$.withdrawalInProgress.length()").value(0));
		decide(approver, RUNS + run + "/approve").andExpect(status().isConflict());
		// The next run takes it again.
		run(finance, "RENT").andExpect(status().isCreated());
		assertThat(withdrawalCount(payee)).isEqualTo(2);
		assertLedgerBalanced();
	}

	@Test
	void cashIsPaidInWholeRupees() throws Exception {
		Account payee = withBank("Cora Cash");
		investors.enrolInNetwork(payee);
		chooseMode(payee, "OFFICE_CASH");
		credit(payee, "800.75", "RENT_CASH");

		run(finance, "RENT").andExpect(status().isCreated());

		assertThat(jdbc.queryForObject("SELECT amount FROM withdrawals WHERE user_id = ?", java.math.BigDecimal.class, payee.id()))
			.isEqualByComparingTo("800");
		// The paise stay in the wallet.
		summary(payee).andExpect(jsonPath("$.balances[0].amount").value("0.75"));
	}

	@Test
	void twoClicksOnGenerateMakeOneRun() throws Exception {
		Account investor = withBank("Nina Network");
		investors.enrolInNetwork(investor);
		credit(investor, "1000", "RENT_BANK");
		Integer before = jdbc.queryForObject("SELECT count(*) FROM withdrawal_runs", Integer.class);

		// Finding L-4: the runs take turns; the second finds nothing left and is not recorded.
		var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
		try {
			List<java.util.concurrent.Future<String>> answers = new java.util.ArrayList<>();
			for (int i = 0; i < 2; i++) {
				answers.add(pool.submit(() -> run(finance, "RENT").andExpect(status().isCreated()).andReturn().getResponse()
					.getContentAsString()));
			}
			List<Object> ids = new java.util.ArrayList<>();
			for (var answer : answers) {
				ids.add(JsonPath.read(answer.get(), "$.id"));
			}
			assertThat(ids).filteredOn(java.util.Objects::nonNull).hasSize(1);
		}
		finally {
			pool.shutdown();
		}
		assertThat(withdrawalCount(investor)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM withdrawal_runs", Integer.class)).isEqualTo(before + 1);
	}

	@Test
	void rentOnAUnitPaidAtTheOfficeGoesToTheCashBalance() throws Exception {
		// Only network investors pay at the office.
		Account investor = investors.approvedInvestor();
		investors.enrolInNetwork(investor);
		String orderId = investors.placeOrder(investor, new OfferingFixtures(mvc, api.admin()).networkPlan(), 1);
		String paymentId = JsonPath.read(mvc.perform(post("/api/v1/orders/{id}/payments", orderId)
				.header(HttpHeaders.AUTHORIZATION, investor.bearer()).header("Idempotency-Key", key())
				.contentType(MediaType.APPLICATION_JSON).content("{\"method\":\"OFFICE_CASH\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		api.takePayment(paymentId, finance);
		mvc.perform(post("/api/v1/admin/payments/{id}/confirm", paymentId).header(HttpHeaders.AUTHORIZATION, finance.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"externalReference\":\"CR-" + paymentId + "\",\"amountReceived\":\"50000\"}"))
			.andExpect(status().isOk());
		assertThat(jdbc.queryForList("SELECT paid_at_office FROM holdings WHERE order_id = ?::uuid", Boolean.class, orderId))
			.containsExactly(true);
	}

	@Test
	void runsLeaveOnlineInvestorsOutAndTheyWithdrawThemselves() throws Exception {
		Account online = withBank("Otto Online");
		credit(online, "1000", "RENT_BANK");
		Account network = withBank("Nia Network");
		investors.enrolInNetwork(network);
		credit(network, "1000", "RENT_BANK");

		String run = run(finance, "RENT").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

		assertThat(withdrawalCount(network)).isEqualTo(1);
		assertThat(withdrawalCount(online)).isZero();
		// Not even listed as left out: a run is simply not for them.
		assertThat((List<Object>) JsonPath.read(run, "$.skipped[?(@.userId == '" + online.id() + "')]")).isEmpty();

		mvc.perform(post("/api/v1/withdrawals").header(HttpHeaders.AUTHORIZATION, online.bearer())
				.header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON).content("{\"balance\":\"RENT_BANK\",\"amount\":\"1000\",\"password\":\"" + TestApi.PASSWORD + "\"}"))
			.andExpect(status().isCreated());
		assertThat(withdrawalCount(online)).isEqualTo(1);
	}

	@Test
	void onlineInvestorsAreAlwaysPaidByBank() throws Exception {
		Account investor = withBank("Oma Online");
		mvc.perform(get("/api/v1/withdrawals/referral-mode").header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(jsonPath("$.mode").value("BANK_TRANSFER"))
			.andExpect(jsonPath("$.changeable").value(false));
		chooseMode(investor, "OFFICE_CASH").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString("always paid by bank")));
		mvc.perform(put("/api/v1/admin/users/{id}/referral-mode", investor.id()).header(HttpHeaders.AUTHORIZATION, finance.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"OFFICE_CASH\"}"))
			.andExpect(status().isUnprocessableContent());
	}

	@Test
	void networkInvestorsChooseHowTheyArePaidAtAnyTime() throws Exception {
		Account investor = withBank("Ivy Example");
		investors.enrolInNetwork(investor);
		mvc.perform(get("/api/v1/withdrawals/referral-mode").header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(jsonPath("$.mode").value("BANK_TRANSFER"))
			.andExpect(jsonPath("$.chosen").value(false))
			.andExpect(jsonPath("$.changeable").value(true));
		chooseMode(investor, "OFFICE_CASH").andExpect(status().isOk())
			.andExpect(jsonPath("$.mode").value("OFFICE_CASH")).andExpect(jsonPath("$.chosen").value(true));
		chooseMode(investor, "BANK_TRANSFER").andExpect(status().isOk())
			.andExpect(jsonPath("$.mode").value("BANK_TRANSFER"));

		// Staff change it on the investor's request.
		mvc.perform(put("/api/v1/admin/users/{id}/referral-mode", investor.id()).header(HttpHeaders.AUTHORIZATION, finance.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"OFFICE_CASH\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("OFFICE_CASH"));
		assertThat(api.auditCount("REFERRAL_PAYOUT_MODE_CHOSEN", investor.id())).isEqualTo(3);

		// Without a verified bank account, it defaults to cash and bank cannot be chosen.
		Account noBank = investors.approvedInvestor();
		investors.enrolInNetwork(noBank);
		mvc.perform(get("/api/v1/withdrawals/referral-mode").header(HttpHeaders.AUTHORIZATION, noBank.bearer()))
			.andExpect(jsonPath("$.mode").value("OFFICE_CASH"));
		chooseMode(noBank, "BANK_TRANSFER").andExpect(status().isUnprocessableContent());
	}

	// ----------------------------------------------------------------------------- helpers

	@Test
	void anAdminSetsTheMinimumWithdrawalForTheNextRuns() throws Exception {
		Account admin = api.admin();
		Account investor = withBank("Erin Minimum");
		investors.enrolInNetwork(investor);
		credit(investor, "1500", "RENT_BANK");
		try {
			// Super admins set it; finance, which pays withdrawals, only sees it.
			minimum(api.staff("ADMIN"), "2000").andExpect(status().isForbidden());
			minimum(api.staff("FINANCE"), "2000").andExpect(status().isForbidden());
			Account payer = api.staff("HO_FINANCE_EXECUTIVE");
			minimum(payer, "2000").andExpect(status().isForbidden());
			mvc.perform(get("/api/v1/admin/settings/withdrawals").header(HttpHeaders.AUTHORIZATION, payer.bearer())).andExpect(status().isOk());
			minimum(api.staff("SUPPORT"), "2000").andExpect(status().isForbidden());
			minimum(admin, "0").andExpect(status().isBadRequest());
			minimum(admin, "12.345").andExpect(status().isBadRequest());
			minimum(api.staff("SUPER_ADMIN"), "2000").andExpect(status().isOk())
				.andExpect(jsonPath("$.minimumAmount").value(2000))
				.andExpect(jsonPath("$.defaultAmount").value(50))
				.andExpect(jsonPath("$.updatedAt").isNotEmpty());
			mvc.perform(get("/api/v1/admin/settings/withdrawals").header(HttpHeaders.AUTHORIZATION, finance.bearer()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.minimumAmount").value(2000))
				.andExpect(jsonPath("$.currency").value("INR"));
			mvc.perform(get("/api/v1/withdrawals/policy").header(HttpHeaders.AUTHORIZATION, investor.bearer()))
				.andExpect(jsonPath("$.minimumAmount").value(2000));

			// ₹1,500 is now below the minimum: it stays in the wallet.
			run(finance, "RENT").andExpect(status().isCreated());
			assertThat(withdrawalCount(investor)).isZero();

			minimum(admin, "1000").andExpect(status().isOk());
			run(finance, "RENT").andExpect(status().isCreated());
			assertThat(withdrawalCount(investor)).isEqualTo(1);
			assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'WITHDRAWAL_MINIMUM_CHANGED'",
					Integer.class)).isGreaterThanOrEqualTo(2);
		}
		finally {
			jdbc.update("UPDATE withdrawal_settings SET minimum_amount = NULL, updated_at = NULL, updated_by = NULL");
		}
	}

	private ResultActions minimum(Account actor, String amount) throws Exception {
		return mvc.perform(put("/api/v1/admin/settings/withdrawals").header(HttpHeaders.AUTHORIZATION, actor.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"minimumAmount\":\"" + amount + "\"}"));
	}

	/** A rent ({@code RENT}) or referral ({@code REFERRAL}) withdrawal run. */
	private ResultActions run(Account actor, String kind) throws Exception {
		return mvc.perform(post("/api/v1/admin/withdrawal-runs").param("kind", kind)
			.header(HttpHeaders.AUTHORIZATION, actor.bearer()));
	}

	private byte[] download(String batchId, String filename) throws Exception {
		return mvc.perform(get("/api/v1/admin/withdrawal-batches/{id}/file", batchId)
				.header(HttpHeaders.AUTHORIZATION, finance.bearer()))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CONTENT_TYPE, XLSX))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString(filename)))
			.andReturn().getResponse().getContentAsByteArray();
	}

	private ResultActions summary(Account investor) throws Exception {
		return mvc.perform(get("/api/v1/earnings/summary").header(HttpHeaders.AUTHORIZATION, investor.bearer()));
	}

	private ResultActions chooseMode(Account investor, String mode) throws Exception {
		return mvc.perform(put("/api/v1/withdrawals/referral-mode").header(HttpHeaders.AUTHORIZATION, investor.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"" + mode + "\"}"));
	}

	private int withdrawalCount(Account investor) {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM withdrawals WHERE user_id = ?::uuid", Integer.class, investor.id());
		return count == null ? 0 : count;
	}

	/** An approved investor with a verified primary bank account in their name. */
	private Account withBank(String name) throws Exception {
		Account investor = investors.approvedInvestor();
		jdbc.update("UPDATE users SET first_name = ?, last_name = '' WHERE id = ?", name, investor.id());
		String number = String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000L, 999_999_999_999L));
		String bankAccountId = JsonPath.read(mvc.perform(BankAccountUploads.addAccount("""
						{"accountHolderName":"%s","country":"US","currency":"INR",
						 "accountNumber":"%s","routingCode":"HDFC0001234"}
						""".formatted(name, number)).header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		api.assignReview("bank-accounts", bankAccountId, finance);
		mvc.perform(post("/api/v1/admin/bank-accounts/{id}/verify", bankAccountId).header(HttpHeaders.AUTHORIZATION, finance.bearer()))
			.andExpect(status().isOk());
		return investor;
	}

	private void credit(Account investor, String amount, String balance) throws Exception {
		mvc.perform(post("/api/v1/admin/ledger/adjustments").header(HttpHeaders.AUTHORIZATION, api.admin().bearer())
				.header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON).content("""
						{"userId":"%s","currency":"INR","direction":"CREDIT","amount":"%s","reason":"Test funding","balance":"%s"}
						""".formatted(investor.id(), amount, balance)))
			.andExpect(status().isCreated());
	}

	private ResultActions tasks(Account actor, String view, String batchId) throws Exception {
		return mvc.perform(get("/api/v1/admin/finance-tasks").param("view", view).param("batchId", batchId)
			.header(HttpHeaders.AUTHORIZATION, actor.bearer()));
	}

	private ResultActions search(String query) throws Exception {
		return mvc.perform(get("/api/v1/admin/finance-tasks").param("view", "OPEN").param("q", query)
			.header(HttpHeaders.AUTHORIZATION, finance.bearer()));
	}

	/** The investor's withdrawal (finance task) in the batch. */
	private String task(Account investor, String batchId) {
		return jdbc.queryForObject("SELECT id::text FROM withdrawals WHERE user_id = ?::uuid AND batch_id = ?::uuid",
				String.class, investor.id(), batchId);
	}

	private String statusOf(String withdrawalId) {
		return jdbc.queryForObject("SELECT status FROM withdrawals WHERE id = ?::uuid", String.class, withdrawalId);
	}

	private ResultActions decide(Account actor, String url) throws Exception {
		return mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, actor.bearer()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"reason\":\"Not this time\"}"));
	}

	private ResultActions updateTask(String withdrawalId, String outcome, String reference, String reason) throws Exception {
		return updateTask(finance, withdrawalId, outcome, reference, reason);
	}

	private ResultActions updateTask(Account actor, String withdrawalId, String outcome, String reference, String reason)
			throws Exception {
		String body = "{\"outcome\":\"" + outcome + "\"" + (reference == null ? "" : ",\"reference\":\"" + reference + "\"")
				+ (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}";
		api.takeFinanceTask(withdrawalId, actor);
		return mvc.perform(post("/api/v1/admin/finance-tasks/{id}", withdrawalId).header(HttpHeaders.AUTHORIZATION, actor.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	/** The investor's row of a sheet, found by their user code ("SL03500"). */
	private List<String> row(List<List<String>> rows, Account investor) {
		String code = code(investor);
		return rows.stream().filter(r -> r.get(2).equals(code)).findFirst().orElseThrow();
	}

	private String code(Account investor) {
		return "SL" + String.format("%05d", jdbc.queryForObject("SELECT user_number FROM users WHERE id = ?::uuid", Long.class,
				investor.id()));
	}

	private static List<List<String>> read(byte[] xlsx) throws Exception {
		List<List<String>> rows = new ArrayList<>();
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(xlsx))) {
			for (Row row : workbook.getFirstSheet().read()) {
				List<String> cells = new ArrayList<>();
				for (int c = 0; c < row.getCellCount(); c++) {
					cells.add(row.getCell(c) == null ? "" : row.getCellText(c));
				}
				rows.add(cells);
			}
		}
		return rows;
	}

	private static String key() {
		return UUID.randomUUID().toString();
	}

	private void assertLedgerBalanced() {
		List<Boolean> balanced = jdbc.queryForList("""
				SELECT sum(CASE direction WHEN 'DEBIT' THEN amount ELSE -amount END) = 0
				FROM ledger_entries e JOIN ledger_transactions t ON t.id = e.transaction_id GROUP BY t.currency
				""", Boolean.class);
		assertThat(balanced).containsOnly(true);
	}

}
