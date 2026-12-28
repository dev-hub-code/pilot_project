package com.sealease.backend.branchcash;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.branch.BranchIntegrationTest;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.InvestorFixtures;
import com.sealease.backend.support.OfferingFixtures;
import com.sealease.backend.support.TestApi;
import com.sealease.backend.support.TestApi.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Investors' cash at a branch: in the book at once, confirmed by Head Office, and never paid or handed back twice. */
@IntegrationTest
class CashDeskIntegrationTest {

	private static final String CASH = "/api/v1/admin/branch-cash";
	private static final String MOVEMENTS = CASH + "/movements";
	private static final String SHOWN = "{\"identity\":\"PAN\"}";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private TestApi api;
	private InvestorFixtures investors;
	private Account admin;
	private Account approver;
	private Account clerk;
	private Account manager;
	private Account payer;
	private Account checker;
	private String satara;
	private Account investor;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		investors = new InvestorFixtures(mvc, jdbc, api);
		admin = api.admin();
		approver = api.staff("HO_FINANCE_MANAGER");
		checker = api.staff("HO_PAYMENT_EXECUTIVE");
		payer = api.staff("HO_FINANCE_EXECUTIVE");
		satara = BranchIntegrationTest.createBranch(mvc, admin, "Satara");
		clerk = branchStaff("BRANCH_FINANCE_EXECUTIVE", satara);
		manager = branchStaff("BRANCH_MANAGER", satara);
		settings("200000", "200000", true, true).andExpect(status().isNoContent());
		investor = investorAt(satara);
	}

	@Test
	void cashIsInTheBookAtOnceAndTheInvestmentStartsOnceHeadOfficeConfirms() throws Exception {
		String payment = cashPayment(investor);
		mvc.perform(post("/api/v1/payments/{id}/receipt", payment).header(HttpHeaders.AUTHORIZATION, investor.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"receiptNumber\":\"X-1\"}")).andExpect(status().isUnprocessableContent());
		api.takePayment(payment, checker);
		confirm(checker, payment, "X-1").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString("not recorded")));
		as(clerk, get(CASH + "/{id}/desk", satara)).andExpect(jsonPath("$[*].id", contains(payment)))
			.andExpect(jsonPath("$[0].kind").value("INVESTOR_IN")).andExpect(jsonPath("$[0].amount.amount").value("50000.00"));

		take(clerk, payment, "49999").andExpect(status().isUnprocessableContent());
		take(manager, payment, "50000").andExpect(status().isForbidden());
		take(admin, payment, "50000").andExpect(status().isForbidden());
		String receipt = JsonPath.read(take(clerk, payment, "50000").andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString(), "$.reference");
		position("50000.00", "0.00", "50000.00");
		assertThat(posted("INVESTOR_CASH_RECEIVED", payment)).containsExactlyInAnyOrder("BRANCH_CASH D 50000", "CASH_TO_CONFIRM C 50000");
		assertThat(holdings(investor)).isZero();
		reconciles();

		as(checker, get("/api/v1/admin/payments").param("status", "PENDING").param("q", payment(payment)))
			.andExpect(jsonPath("$.content[0].cashBranch").value(containsString("Satara"))).andExpect(jsonPath("$.content[0].receiptNumber").value(receipt))
			.andExpect(jsonPath("$.content[0].cashReceivedBy").isNotEmpty());
		confirm(checker, payment, "WRONG").andExpect(status().isUnprocessableContent());
		confirm(checker, payment, receipt).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCEEDED"));
		assertThat(posted("DEPOSIT_RECEIVED", payment)).containsExactlyInAnyOrder("CASH_TO_CONFIRM D 50000", "INVESTOR_PRINCIPAL C 50000");
		assertThat(holdings(investor)).isEqualTo(1);
		position("50000.00", "0.00", "50000.00");
		reconciles();

		String record = JsonPath.read(as(clerk, get(CASH + "/{id}/desk/records", satara)).andReturn().getResponse()
			.getContentAsString(), "$.content[0].id");
		assertThat(as(clerk, get(CASH + "/desk-records/{id}/receipt", record)).andExpect(status().isOk()).andReturn()
			.getResponse().getContentAsByteArray()).startsWith("%PDF".getBytes());
	}

	@Test
	void refusedCashStaysInTheBookUntilHeadOfficeAllowsItBack() throws Exception {
		String payment = cashPayment(investor);
		take(clerk, payment, "50000").andExpect(status().isOk());
		api.takePayment(payment, checker);
		as(checker, post("/api/v1/admin/payments/{id}/reject", payment), "{\"reason\":\"Source unclear\"}")
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUND_REQUIRED"));
		position("50000.00", "50000.00", "0.00");
		handBack(clerk, payment).andExpect(status().isUnprocessableContent());

		authorizeRefund(payment);
		assertThat(orderOf(payment)).isEqualTo("PENDING_PAYMENT null");
		as(clerk, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[*].key", hasItem("cash-desk-refund")));
		as(clerk, post(CASH + "/{b}/desk/payments/{id}/hand-back", satara, payment), "{}").andExpect(status().isBadRequest());
		assertThat(together(3, i -> handBack(clerk, payment))).containsOnly(200);
		position("0.00", "0.00", "0.00");
		assertThat(posted("DEPOSIT_REFUNDED", payment)).containsExactlyInAnyOrder("DEPOSITS_TO_REFUND D 50000", "BRANCH_CASH C 50000");
		assertThat(jdbc.queryForObject("SELECT status FROM payments WHERE id = ?::uuid", String.class, payment)).isEqualTo("REFUNDED");
		assertThat(orderOf(payment)).isEqualTo("CANCELLED Payment refunded");
		reconciles();
	}

	@Test
	void handingCashBackKeepsAnOrderTheInvestorIsPayingAgain() throws Exception {
		String payment = cashPayment(investor);
		take(clerk, payment, "50000").andExpect(status().isOk());
		api.takePayment(payment, checker);
		as(checker, post("/api/v1/admin/payments/{id}/reject", payment), "{\"reason\":\"Source unclear\"}").andExpect(status().isOk());
		String order = jdbc.queryForObject("SELECT order_id::text FROM payments WHERE id = ?::uuid", String.class, payment);
		mvc.perform(post("/api/v1/orders/{id}/payments", order).header(HttpHeaders.AUTHORIZATION, investor.bearer())
			.header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"method\":\"OFFICE_CASH\"}")).andExpect(status().isCreated());

		authorizeRefund(payment);
		handBack(clerk, payment).andExpect(status().isOk());
		assertThat(orderOf(payment)).isEqualTo("PENDING_PAYMENT null");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM payments WHERE order_id = ?::uuid AND status = 'PENDING'", Integer.class,
				order)).isEqualTo(1);
		reconciles();
	}

	@Test
	void cashForACancelledOrderIsNeverForgotten() throws Exception {
		String payment = cashPayment(investor);
		take(clerk, payment, "50000").andExpect(status().isOk());
		String order = jdbc.queryForObject("SELECT order_id::text FROM payments WHERE id = ?::uuid", String.class, payment);
		mvc.perform(post("/api/v1/orders/{id}/cancel", order).header(HttpHeaders.AUTHORIZATION, investor.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is2xxSuccessful());
		assertThat(jdbc.queryForObject("SELECT status FROM payments WHERE id = ?::uuid", String.class, payment)).isEqualTo("REFUND_REQUIRED");
		position("50000.00", "50000.00", "0.00");
		reconciles();
	}

	@Test
	void anApprovedWithdrawalIsPaidOnceFromTheBranchsCash() throws Exception {
		String withdrawal = cashWithdrawal(investor, "700");
		as(clerk, get(CASH + "/{id}/desk", satara)).andExpect(jsonPath("$[0].blocked").value(containsString("Not enough")));
		pay(clerk, withdrawal).andExpect(status().isUnprocessableContent());
		position("0.00", "700.00", "-700.00");
		opening("1000");
		position("1000.00", "700.00", "300.00");

		// Promised to the investor: not free for anything else. Head Office cannot mark it paid either.
		ask(manager, "EXPENSE", satara, "400", ",\"category\":\"OFFICE\"").andExpect(status().isUnprocessableContent());
		api.takeFinanceTask(withdrawal, payer);
		as(payer, post("/api/v1/admin/finance-tasks/{id}", withdrawal), "{\"outcome\":\"PAID\",\"reference\":\"C1\"}")
			.andExpect(status().isUnprocessableContent());
		pay(manager, withdrawal).andExpect(status().isForbidden());
		pay(payer, withdrawal).andExpect(status().isForbidden());

		assertThat(together(4, i -> pay(clerk, withdrawal))).containsOnly(200);
		position("300.00", "0.00", "300.00");
		assertThat(posted("WITHDRAWAL_PAYOUT", withdrawal)).containsExactlyInAnyOrder("WITHDRAWALS_IN_TRANSIT D 700", "BRANCH_CASH C 700");
		assertThat(jdbc.queryForObject("SELECT status FROM withdrawals WHERE id = ?::uuid", String.class, withdrawal)).isEqualTo("PAID");
		pay(branchStaff("BRANCH_FINANCE_EXECUTIVE", satara), withdrawal).andExpect(status().isConflict());
		reconciles();
	}

	@Test
	void twoPayoutsNeverShareTheSameCash() throws Exception {
		Account second = investorAt(satara);
		List<String> both = List.of(cashWithdrawal(investor, "700"), cashWithdrawal(second, "700"));
		opening("1000");
		Account colleague = branchStaff("BRANCH_FINANCE_EXECUTIVE", satara);
		assertThat(together(2, i -> pay(i == 0 ? clerk : colleague, both.get(i)))).containsExactlyInAnyOrder(200, 422);
		position("300.00", "700.00", "-400.00");
		reconciles();
	}

	@Test
	void aRequestedWithdrawalNeedsItsApprovalAtTheMomentOfPayment() throws Exception {
		opening("5000");
		String withdrawal = cashWithdrawal(investor, "700");
		setRequested(withdrawal, "APPROVED", clerk);
		pay(clerk, withdrawal).andExpect(status().isForbidden());
		setRequested(withdrawal, "PENDING_APPROVAL", null);
		pay(clerk, withdrawal).andExpect(status().isConflict());
		setRequested(withdrawal, "APPROVED", approver);
		jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", investor.id());
		pay(clerk, withdrawal).andExpect(status().isUnprocessableContent());
		jdbc.update("UPDATE users SET status = 'ACTIVE' WHERE id = ?", investor.id());
		pay(clerk, withdrawal).andExpect(status().isOk()).andExpect(jsonPath("$.amount.amount").value("700.00"))
			.andExpect(jsonPath("$.identity").value("PAN"));
	}

	@Test
	void oneInvestorsCashIsLimitedPerDay() throws Exception {
		settings("200000", "60000", true, true).andExpect(status().isNoContent());
		take(clerk, cashPayment(investor), "50000").andExpect(status().isOk());
		take(clerk, cashPayment(investor), "50000").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString("already used")));
		take(clerk, cashPayment(investorAt(satara)), "50000").andExpect(status().isOk());
	}

	@Test
	void anotherBranchReachesNothing() throws Exception {
		opening("1000");
		String pune = BranchIntegrationTest.createBranch(mvc, admin, "Pune");
		Account other = branchStaff("BRANCH_FINANCE_EXECUTIVE", pune);
		String payment = cashPayment(investor);
		String withdrawal = cashWithdrawal(investor, "600");
		as(other, get(CASH + "/{id}/desk", satara)).andExpect(status().isNotFound());
		as(other, get(CASH + "/{id}/desk/records", satara)).andExpect(status().isNotFound());
		take(other, payment, "50000").andExpect(status().isNotFound());
		// Nor through their own branch.
		as(other, get(CASH + "/{id}/desk", pune)).andExpect(jsonPath("$", hasSize(0)));
		as(other, post(CASH + "/{b}/desk/payments/{id}/take", pune, payment), "{\"amount\":\"50000\"}").andExpect(status().isNotFound());
		as(other, post(CASH + "/{b}/desk/withdrawals/{id}/pay", pune, withdrawal), SHOWN).andExpect(status().isNotFound());
		String record = JsonPath.read(take(clerk, payment, "50000").andReturn().getResponse().getContentAsString(), "$.id");
		as(other, post(CASH + "/{b}/desk/payments/{id}/hand-back", pune, payment), SHOWN).andExpect(status().isNotFound());
		as(other, get(CASH + "/desk-records/{id}/receipt", record)).andExpect(status().isNotFound());
	}

	@Test
	void reportsAndTheDayOverviewFollowTheBranch() throws Exception {
		String pune = BranchIntegrationTest.createBranch(mvc, admin, "Pune");
		Account other = branchStaff("BRANCH_MANAGER", pune);
		Account relations = branchStaff("BRANCH_RELATIONSHIP_MANAGER", satara);
		Account auditor = api.staff("HO_AUDITOR");
		String payment = cashPayment(investor);
		String receipt = JsonPath.read(take(clerk, payment, "50000").andReturn().getResponse().getContentAsString(), "$.reference");
		cashWithdrawal(investor, "900");

		// The day, side by side.
		as(manager, get(CASH + "/days")).andExpect(jsonPath("$.branches[*].branchId", contains(satara)))
			.andExpect(jsonPath("$.branches[0].status").value("OPEN")).andExpect(jsonPath("$.total.received.amount").value("50000.00"))
			.andExpect(jsonPath("$.total.toApprove.amount").value("50000.00")).andExpect(jsonPath("$.total.toDeliver.amount").value("900.00"))
			.andExpect(jsonPath("$.total.balance.amount").value("50000.00"));
		as(other, get(CASH + "/days")).andExpect(jsonPath("$.branches[*].branchId", contains(pune)))
			.andExpect(jsonPath("$.branches[0].status").value("NO_CASH")).andExpect(jsonPath("$.total.received.amount").value("0.00"));
		as(auditor, get(CASH + "/days")).andExpect(jsonPath("$.branches[*].branchId", hasItem(satara)))
			.andExpect(jsonPath("$.branches[*].branchId", hasItem(pune)));
		as(manager, get("/api/v1/admin/dashboard"))
			.andExpect(jsonPath("$[0].metrics[?(@.label=='Cash received from investors')].amount.amount", contains("50000.00")));
		as(other, get("/api/v1/admin/dashboard"))
			.andExpect(jsonPath("$[0].metrics[?(@.label=='Cash received from investors')].amount.amount", contains("0.00")));

		// Every report by branch: the branch's own rows, and none of another branch however they ask.
		String[] all = { "branch-days", "branch-cash-book", "branch-cash-received", "branch-cash-to-pay", "branch-investors",
				"branch-payments", "branch-withdrawals", "branch-performance" };
		for (String key : all) {
			report(manager, key, "").andExpect(status().isOk()).andExpect(jsonPath("$.totalRows").value(1));
			report(auditor, key, satara).andExpect(jsonPath("$.totalRows").value(1));
			report(other, key, satara).andExpect(status().isOk()).andExpect(jsonPath("$.totalRows").value(0));
			report(other, key, "").andExpect(jsonPath("$.totalRows").value(key.equals("branch-performance") ? 1 : 0));
		}
		report(manager, "branch-cash-approved", "").andExpect(jsonPath("$.totalRows").value(0));
		api.takePayment(payment, checker);
		confirm(checker, payment, receipt).andExpect(status().isOk());
		report(manager, "branch-cash-approved", "").andExpect(jsonPath("$.totalRows").value(1));
		report(manager, "branch-investments", "").andExpect(jsonPath("$.totalRows").value(1));

		// Not the company's, not the cash for who only looks after investors, and nothing to download.
		report(manager, "trial-balance", "").andExpect(status().isForbidden());
		report(relations, "branch-investors", "").andExpect(jsonPath("$.totalRows").value(1));
		report(relations, "branch-cash-book", "").andExpect(status().isForbidden());
		report(manager, "branch-cash-book/export", "").andExpect(status().isForbidden());
		report(manager, "branch-days", "x").andExpect(status().isBadRequest());
		for (String url : List.of("overview", "history")) {
			as(manager, get("/api/v1/admin/analytics/" + url)).andExpect(status().isForbidden());
		}
		as(manager, get("/api/v1/admin/analytics/catalog")).andExpect(jsonPath("$[*].key", contains("BRANCH")));
		as(auditor, get("/api/v1/admin/analytics/reports/branch-days/export").param("format", "csv").param("branch", satara))
			.andExpect(status().isOk());

		as(approver, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[?(@.key=='branch-over-limit')]", hasSize(0)));
		settings("40000", "200000", true, true).andExpect(status().isNoContent());
		as(manager, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[*].key", hasItem("branch-over-limit")));
		as(other, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[?(@.key=='branch-over-limit')]", hasSize(0)));
	}

	@Test
	void movingTheInvestorLeavesTheirWaitingCashWhereItWas() throws Exception {
		String pune = openBranch("Pune");
		Account other = branchStaff("BRANCH_FINANCE_EXECUTIVE", pune);
		opening("1000");
		String payment = cashPayment(investor);
		String withdrawal = cashWithdrawal(investor, "700");
		as(admin, put("/api/v1/admin/users/{id}/branch", investor.id()), "{\"branchId\":\"" + pune + "\",\"reason\":\"Moved house\"}")
			.andExpect(status().isOk());

		position("1000.00", "700.00", "300.00");
		as(other, get(CASH + "/{id}/desk", pune)).andExpect(jsonPath("$", hasSize(0)));
		as(other, post(CASH + "/{b}/desk/payments/{id}/take", pune, payment), "{\"amount\":\"50000\"}").andExpect(status().isNotFound());
		as(other, post(CASH + "/{b}/desk/withdrawals/{id}/pay", pune, withdrawal), SHOWN).andExpect(status().isNotFound());
		as(investor, get("/api/v1/withdrawals/policy")).andExpect(jsonPath("$.officeAddress").value(containsString("Satara")));
		take(clerk, payment, "50000").andExpect(status().isOk());
		pay(clerk, withdrawal).andExpect(status().isOk());
		as(investor, get("/api/v1/withdrawals/policy")).andExpect(jsonPath("$.officeAddress").value(containsString("Pune")));
		reconciles();
	}

	@Test
	void onlyHeadOfficeMovesWaitingCashToABranchThatDoesIt() throws Exception {
		String pune = openBranch("Pune");
		Account other = branchStaff("BRANCH_FINANCE_EXECUTIVE", pune);
		opening("1000");
		String payment = cashPayment(investor);
		String withdrawal = cashWithdrawal(investor, "700");
		for (Account who : List.of(clerk, manager, payer)) {
			move(who, "withdrawals", withdrawal, satara, pune, "Closer").andExpect(status().isForbidden());
		}
		move(approver, "withdrawals", withdrawal, satara, pune, " ").andExpect(status().isBadRequest());
		move(approver, "withdrawals", withdrawal, satara, satara, "Closer").andExpect(status().isBadRequest());
		move(approver, "withdrawals", withdrawal, pune, satara, "Closer").andExpect(status().isNotFound());
		String closed = BranchIntegrationTest.createBranch(mvc, admin, "Karad");
		move(approver, "withdrawals", withdrawal, satara, closed, "Closer").andExpect(status().isUnprocessableContent());

		move(approver, "withdrawals", withdrawal, satara, pune, "Closer").andExpect(status().isNoContent());
		move(approver, "payments", payment, satara, pune, "Closer").andExpect(status().isNoContent());
		assertThat(api.auditCount("INVESTOR_CASH_MOVED", withdrawal)).isEqualTo(1);
		position("1000.00", "0.00", "1000.00");
		pay(clerk, withdrawal).andExpect(status().isNotFound());
		as(other, get(CASH + "/{id}/desk", pune)).andExpect(jsonPath("$", hasSize(2)));
		as(other, post(CASH + "/{b}/desk/payments/{id}/take", pune, payment), "{\"amount\":\"50000\"}").andExpect(status().isOk());
		as(other, post(CASH + "/{b}/desk/withdrawals/{id}/pay", pune, withdrawal), SHOWN).andExpect(status().isOk());
		move(approver, "withdrawals", withdrawal, pune, satara, "Late").andExpect(status().isConflict());
		move(approver, "payments", payment, pune, satara, "Late").andExpect(status().isConflict());
		reconciles();
	}

	@Test
	void switchingABranchOffKeepsItsWaitingCashUntilHeadOfficeMovesIt() throws Exception {
		opening("1000");
		String payment = cashPayment(investor);
		String withdrawal = cashWithdrawal(investor, "700");
		settings("200000", "200000", false, false).andExpect(status().isNoContent());

		// Nobody can take or pay it, at the branch or at Head Office, and it is still owed.
		take(clerk, payment, "50000").andExpect(status().isUnprocessableContent());
		pay(clerk, withdrawal).andExpect(status().isUnprocessableContent());
		api.takePayment(payment, checker);
		confirm(checker, payment, "OFFICE-1").andExpect(status().isUnprocessableContent());
		api.takeFinanceTask(withdrawal, payer);
		String paid = "{\"outcome\":\"PAID\",\"reference\":\"C-%s\"}".formatted(withdrawal);
		as(payer, post("/api/v1/admin/finance-tasks/{id}", withdrawal), paid).andExpect(status().isUnprocessableContent());
		position("1000.00", "700.00", "300.00");
		as(approver, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.position.stranded").value(2));
		as(approver, get(CASH + "/{id}/desk", satara)).andExpect(jsonPath("$[*].blocked", everyItem(containsString("Head Office must move"))));
		as(approver, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[*].key", hasItem("branch-cash-stranded")));
		as(investor, get("/api/v1/withdrawals/policy")).andExpect(jsonPath("$.officeAddress").value(containsString("does not handle cash")));

		String office = jdbc.queryForObject("SELECT id::text FROM branches WHERE head_office", String.class);
		move(approver, "withdrawals", withdrawal, satara, office, "Branch stopped cash").andExpect(status().isNoContent());
		move(approver, "payments", payment, satara, office, "Branch stopped cash").andExpect(status().isNoContent());
		as(approver, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.position.stranded").value(0));
		position("1000.00", "0.00", "1000.00");
		as(payer, post("/api/v1/admin/finance-tasks/{id}", withdrawal), paid).andExpect(status().isOk());
		confirm(checker, payment, "OFFICE-" + payment).andExpect(status().isOk());
		reconciles();
	}

	@Test
	void aBranchWithWaitingCashIsNotDeactivated() throws Exception {
		String payment = cashPayment(investor);
		deactivate(satara, "waits at this branch");
		String pune = openBranch("Pune");
		move(approver, "payments", payment, satara, pune, "Closing").andExpect(status().isNoContent());

		// A withdrawal nobody has approved yet counts too. Only Head Office sees it at the desk, to move it.
		String withdrawal = cashWithdrawal(investor, "700");
		for (String early : List.of("SUBMITTED", "UNDER_REVIEW", "PENDING_APPROVAL")) {
			setRequested(withdrawal, early, null);
			deactivate(satara, "waits at this branch");
		}
		as(clerk, get(CASH + "/{id}/desk", satara)).andExpect(jsonPath("$", hasSize(0)));
		as(approver, get(CASH + "/{id}/desk", satara)).andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].blocked").value("Not approved for payment yet"));
		move(approver, "withdrawals", withdrawal, satara, pune, "Closing").andExpect(status().isNoContent());
		as(admin, post("/api/v1/admin/branches/{id}/deactivate", satara), "").andExpect(status().isOk());
	}

	@Test
	void aBranchIsNotDeactivatedWhileItOwesARefundThoughItHoldsNoCash() throws Exception {
		String payment = cashPayment(investor);
		take(clerk, payment, "50000").andExpect(status().isOk());
		as(approver, post(MOVEMENTS + "/{id}/approve", id(ask(manager, "ADJUSTMENT", satara, "50000", ",\"cashIn\":false"))), "{}")
			.andExpect(status().isOk());
		position("0.00", "0.00", "0.00");
		deactivate(satara, "not confirmed yet");
		api.takePayment(payment, checker);
		as(checker, post("/api/v1/admin/payments/{id}/reject", payment), "{\"reason\":\"Source unclear\"}").andExpect(status().isOk());
		deactivate(satara, "handed back");
		reconciles();
	}

	@Test
	void twoBranchesTogetherKeepTheInvestorsDailyLimit() throws Exception {
		String pune = openBranch("Pune");
		Account other = branchStaff("BRANCH_FINANCE_EXECUTIVE", pune);
		Account puneManager = branchStaff("BRANCH_MANAGER", pune);
		opening("5000");
		as(approver, post(MOVEMENTS + "/{id}/approve", id(ask(puneManager, "ADJUSTMENT", pune, "5000", ",\"cashIn\":true"))), "{}")
			.andExpect(status().isOk());
		String here = cashWithdrawal(investor, "700");
		String there = another(here, "701");
		move(approver, "withdrawals", there, satara, pune, "Closer").andExpect(status().isNoContent());
		settings("200000", "1000", true, true).andExpect(status().isNoContent());
		as(approver, put(CASH + "/{id}/settings", pune),
				"{\"limit\":200000,\"investorDailyLimit\":1000,\"collections\":true,\"payouts\":true}").andExpect(status().isNoContent());

		assertThat(together(2, i -> i == 0 ? pay(clerk, here)
				: as(other, post(CASH + "/{b}/desk/withdrawals/{id}/pay", pune, there), SHOWN))).containsExactlyInAnyOrder(200, 422);
		reconciles();
	}

	@Test
	void eachWithdrawalShowsWhereItsCashIsCollected() throws Exception {
		String pune = openBranch("Pune");
		opening("5000");
		String here = cashWithdrawal(investor, "700");
		String there = another(here, "701");
		move(approver, "withdrawals", there, satara, pune, "Closer").andExpect(status().isNoContent());
		as(investor, get("/api/v1/withdrawals/{id}", here)).andExpect(jsonPath("$.cashPoint.name").value(containsString("Satara")))
			.andExpect(jsonPath("$.cashPoint.address").isNotEmpty()).andExpect(jsonPath("$.cashPoint.ready").value(true));
		// Pune has no cash yet, so the investor is not sent there.
		as(investor, get("/api/v1/withdrawals/{id}", there)).andExpect(jsonPath("$.cashPoint.name").value(containsString("Pune")))
			.andExpect(jsonPath("$.cashPoint.ready").value(false)).andExpect(jsonPath("$.cashPoint.awaitingCash").value(true));
		as(investor, get("/api/v1/withdrawals")).andExpect(jsonPath("$.content[*].cashPoint.name", hasSize(2)));
		as(admin, get("/api/v1/admin/withdrawals/{id}", there)).andExpect(jsonPath("$.withdrawal.cashPoint.name").value(containsString("Pune")));

		settings("200000", "200000", true, false).andExpect(status().isNoContent());
		as(investor, get("/api/v1/withdrawals/{id}", here)).andExpect(jsonPath("$.cashPoint.ready").value(false))
			.andExpect(jsonPath("$.cashPoint.address").value(containsString("does not handle cash")));
		settings("200000", "200000", true, true).andExpect(status().isNoContent());
		pay(clerk, here).andExpect(status().isOk());
		as(investor, get("/api/v1/withdrawals/{id}", here)).andExpect(jsonPath("$.cashPoint.name").value(containsString("Satara")))
			.andExpect(jsonPath("$.cashPoint.address").doesNotExist()).andExpect(jsonPath("$.cashPoint.ready").value(false));
	}

	private void deactivate(String branch, String refusal) throws Exception {
		as(admin, post("/api/v1/admin/branches/{id}/deactivate", branch), "").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString(refusal)));
	}

	private String openBranch(String name) throws Exception {
		String id = BranchIntegrationTest.createBranch(mvc, admin, name);
		as(approver, put(CASH + "/{id}/settings", id),
				"{\"limit\":200000,\"investorDailyLimit\":200000,\"collections\":true,\"payouts\":true}").andExpect(status().isNoContent());
		return id;
	}

	private ResultActions move(Account actor, String what, String id, String from, String to, String reason) throws Exception {
		return as(actor, post(CASH + "/{b}/desk/" + what + "/{id}/move", from, id),
				"{\"branchId\":\"%s\",\"reason\":\"%s\"}".formatted(to, reason));
	}

	private ResultActions report(Account viewer, String key, String branch) throws Exception {
		return as(viewer, get("/api/v1/admin/analytics/reports/" + key).param("branch", branch));
	}

	@Test
	void switchedOffTheOfficesOwnProcedureStays() throws Exception {
		settings(null, "1000", true, false).andExpect(status().isBadRequest());
		settings("1000", null, false, true).andExpect(status().isBadRequest());
		settings("200000", "200000", false, false).andExpect(status().isNoContent());
		String payment = cashPayment(investor);
		as(clerk, get(CASH + "/{id}/desk", satara)).andExpect(jsonPath("$", hasSize(0)));
		take(clerk, payment, "50000").andExpect(status().isNotFound());
		api.takePayment(payment, checker);
		confirm(checker, payment, "RC-" + payment).andExpect(status().isOk());
		assertThat(posted("DEPOSIT_RECEIVED", payment)).contains("DEPOSITS_RECEIVED D 50000");
		String withdrawal = cashWithdrawal(investor, "600");
		pay(clerk, withdrawal).andExpect(status().isNotFound());
		api.takeFinanceTask(withdrawal, payer);
		as(payer, post("/api/v1/admin/finance-tasks/{id}", withdrawal), "{\"outcome\":\"PAID\",\"reference\":\"C-%s\"}".formatted(withdrawal))
			.andExpect(status().isOk());
		assertThat(posted("WITHDRAWAL_PAYOUT", withdrawal)).contains("RENTAL_CASH C 600");
	}

	// ----------------------------------------------------------------------------- helpers

	private interface Call {
		ResultActions run(int i) throws Exception;
	}

	private static List<Integer> together(int times, Call call) throws Exception {
		try (var pool = Executors.newFixedThreadPool(times)) {
			List<Callable<Integer>> calls = new ArrayList<>();
			for (int i = 0; i < times; i++) {
				int n = i;
				calls.add(() -> call.run(n).andReturn().getResponse().getStatus());
			}
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> f : pool.invokeAll(calls)) {
				statuses.add(f.get());
			}
			return statuses;
		}
	}

	private Account investorAt(String branch) throws Exception {
		Account account = investors.approvedInvestor();
		investors.enrolInNetwork(account);
		as(admin, put("/api/v1/admin/users/{id}/branch", account.id()), "{\"branchId\":\"" + branch + "\",\"reason\":\"Nearby\"}")
			.andExpect(status().isOk());
		as(account, put("/api/v1/withdrawals/referral-mode"), "{\"mode\":\"OFFICE_CASH\"}").andExpect(status().isOk());
		as(account, get("/api/v1/withdrawals/policy")).andExpect(jsonPath("$.officeAddress").value(containsString("Satara")));
		return account;
	}

	/** The status of a payment's order, and why it closed. */
	private String orderOf(String payment) {
		return jdbc.queryForObject("SELECT o.status || ' ' || coalesce(o.close_reason, 'null') FROM orders o JOIN payments p "
				+ "ON p.order_id = o.id WHERE p.id = ?::uuid", String.class, payment);
	}

	private String cashPayment(Account from) throws Exception {
		String order = investors.placeOrder(from, new OfferingFixtures(mvc, admin).networkPlan(), 1);
		return JsonPath.read(mvc.perform(post("/api/v1/orders/{id}/payments", order).header(HttpHeaders.AUTHORIZATION, from.bearer())
				.header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"method\":\"OFFICE_CASH\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	/** A withdrawal run's cash withdrawal, waiting to be paid. */
	private String cashWithdrawal(Account to, String amount) throws Exception {
		as(admin, post("/api/v1/admin/ledger/adjustments").header("Idempotency-Key", UUID.randomUUID().toString()), """
				{"userId":"%s","currency":"INR","direction":"CREDIT","amount":"%s","reason":"Test funding","balance":"RENT_CASH"}"""
			.formatted(to.id(), amount)).andExpect(status().isCreated());
		api.approveRun(as(admin, post("/api/v1/admin/withdrawal-runs").param("kind", "RENT")).andExpect(status().is2xxSuccessful())
			.andReturn().getResponse().getContentAsString());
		return jdbc.queryForObject("SELECT id::text FROM withdrawals WHERE user_id = ? AND payout_method = 'OFFICE_CASH' "
				+ "ORDER BY created_at DESC LIMIT 1", String.class, to.id());
	}

	/** One more for the same investor while {@code open} waits: from another balance, as referral earnings are. */
	private String another(String open, String amount) throws Exception {
		jdbc.update("UPDATE withdrawals SET balance = 'REFERRAL' WHERE id = ?::uuid", open);
		return cashWithdrawal(investor, amount);
	}

	/** As an investor's own request, reviewed and approved by {@code by}. */
	private void setRequested(String withdrawal, String status, Account by) {
		jdbc.update("""
				UPDATE withdrawals SET origin = 'REQUESTED', status = ?, batch_id = NULL, first_approved_by = ?,
				       first_approved_at = CASE WHEN ?::uuid IS NULL THEN NULL ELSE now() END WHERE id = ?::uuid""", status,
				by == null ? null : by.id(), by == null ? null : by.id(), withdrawal);
	}

	private void authorizeRefund(String payment) throws Exception {
		String request = id(as(admin, post("/api/v1/admin/approvals"), """
				{"type":"PAYMENT_REFUND","reason":"Refused","paymentId":"%s","refund":{"reference":"Cash","reason":"Source unclear"}}"""
			.formatted(payment)));
		as(approver, post("/api/v1/admin/approvals/{id}/approve", request), "{}").andExpect(status().isOk());
	}

	private ResultActions settings(String limit, String daily, boolean collections, boolean payouts) throws Exception {
		return as(approver, put(CASH + "/{id}/settings", satara), "{\"limit\":%s,\"investorDailyLimit\":%s,\"collections\":%s,\"payouts\":%s}"
			.formatted(limit, daily, collections, payouts));
	}

	private void opening(String amount) throws Exception {
		as(approver, post(MOVEMENTS + "/{id}/approve", id(ask(manager, "ADJUSTMENT", satara, amount, ",\"cashIn\":true"))), "{}")
			.andExpect(status().isOk());
	}

	private ResultActions take(Account actor, String payment, String amount) throws Exception {
		return as(actor, post(CASH + "/{b}/desk/payments/{id}/take", satara, payment), "{\"amount\":\"" + amount + "\"}");
	}

	private ResultActions handBack(Account actor, String payment) throws Exception {
		return as(actor, post(CASH + "/{b}/desk/payments/{id}/hand-back", satara, payment), SHOWN);
	}

	private ResultActions pay(Account actor, String withdrawal) throws Exception {
		return as(actor, post(CASH + "/{b}/desk/withdrawals/{id}/pay", satara, withdrawal), SHOWN);
	}

	private ResultActions confirm(Account actor, String payment, String reference) throws Exception {
		return as(actor, post("/api/v1/admin/payments/{id}/confirm", payment),
				"{\"externalReference\":\"%s\",\"amountReceived\":\"50000\"}".formatted(reference));
	}

	private String payment(String id) {
		return jdbc.queryForObject("SELECT provider_reference FROM payments WHERE id = ?::uuid", String.class, id);
	}

	private int holdings(Account of) {
		return jdbc.queryForObject("SELECT count(*) FROM holdings WHERE user_id = ?", Integer.class, of.id());
	}

	private void position(String onHand, String owed, String free) throws Exception {
		as(admin, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.position.onHand.amount").value(onHand))
			.andExpect(jsonPath("$.position.owed.amount").value(owed))
			.andExpect(jsonPath("$.position.free.amount").value(free))
			.andExpect(jsonPath("$.closing.amount").value(onHand));
	}

	private static String body(String kind, String branch, String amount, String more) {
		return "{\"kind\":\"%s\",\"branchId\":\"%s\",\"amount\":\"%s\",\"reason\":\"Needed\"%s}".formatted(kind, branch, amount, more);
	}

	private ResultActions ask(Account actor, String kind, String branch, String amount, String more) throws Exception {
		return as(actor, post(MOVEMENTS).header("Idempotency-Key", UUID.randomUUID().toString()), body(kind, branch, amount, more));
	}

	private static String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	private List<String> posted(String type, String movement) {
		return jdbc.queryForList("""
				SELECT a.account_type || ' ' || left(e.direction, 1) || ' ' || trim_scale(e.amount) FROM ledger_entries e
				JOIN ledger_transactions t ON t.id = e.transaction_id JOIN ledger_accounts a ON a.id = e.account_id
				WHERE t.transaction_type = ? AND t.reference = ?""", String.class, type, movement);
	}

	private void reconciles() throws Exception {
		as(admin, get("/api/v1/admin/reconciliation")).andExpect(status().isOk())
			.andExpect(jsonPath("$.branchCash[*].matches", contains(true, true, true)));
	}

	private Account branchStaff(String role, String branch) throws Exception {
		Account staff = api.staff(role);
		as(admin, put("/api/v1/admin/staff/{id}/branches", staff.id()), "{\"branches\":[\"" + branch + "\"]}")
			.andExpect(status().isNoContent());
		return staff;
	}

	private ResultActions as(Account actor, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, actor.bearer()));
	}

	private ResultActions as(Account actor, MockHttpServletRequestBuilder request, String body) throws Exception {
		return as(actor, request.contentType(MediaType.APPLICATION_JSON).content(body));
	}

}
