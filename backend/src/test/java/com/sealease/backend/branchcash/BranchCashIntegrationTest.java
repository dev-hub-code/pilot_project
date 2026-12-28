package com.sealease.backend.branchcash;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.branch.BranchIntegrationTest;
import com.sealease.backend.support.IntegrationTest;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Branch cash: who may do what, that the books, the ledger and the movements agree, and that no note is spent twice. */
@IntegrationTest
class BranchCashIntegrationTest {

	private static final String CASH = "/api/v1/admin/branch-cash";
	private static final String MOVEMENTS = CASH + "/movements";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private TestApi api;
	private Account admin;
	private Account approver;
	private Account sender;
	private Account accounts;
	private Account manager;
	private String satara;
	private String pune;
	private String bank;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		admin = api.admin();
		approver = api.staff("HO_FINANCE_MANAGER");
		sender = api.staff("HO_FINANCE_EXECUTIVE");
		accounts = api.staff("HO_ACCOUNTS_EXECUTIVE");
		satara = BranchIntegrationTest.createBranch(mvc, admin, "Satara");
		pune = BranchIntegrationTest.createBranch(mvc, admin, "Pune");
		manager = branchStaff("BRANCH_MANAGER", satara);
		bank = api.companyBankAccount().toString();
	}

	@Test
	void fundingGoesFromTheBankToTheBranchThroughFourPeople() throws Exception {
		// No limit, no cash.
		ask(manager, "FUNDING", satara, "5000", "").andExpect(status().isUnprocessableContent());
		limit(satara, "20000");
		String id = id(ask(manager, "FUNDING", satara, "5000", ""));
		as(approver, get(MOVEMENTS + "?branchId=" + satara)).andExpect(jsonPath("$.content[0].can", containsInAnyOrder("APPROVE", "REJECT")));
		as(manager, get(MOVEMENTS)).andExpect(jsonPath("$.content[0].can", contains("CANCEL")));

		act(sender, id, "send", bankSource()).andExpect(status().isConflict());
		act(manager, id, "approve", "{}").andExpect(status().isForbidden());
		act(approver, id, "approve", "{}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
		act(approver, id, "send", bankSource()).andExpect(status().isForbidden());
		act(manager, id, "send", bankSource()).andExpect(status().isForbidden());
		act(sender, id, "send", "{\"bankAccountId\":\"" + bank + "\"}").andExpect(status().isBadRequest());
		act(sender, id, "send", bankSource()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_TRANSIT"));
		position(satara, "0.00", "0.00", "0.00", "5000.00");
		assertThat(posted("BRANCH_CASH_SENT", id)).containsExactlyInAnyOrder("CASH_IN_TRANSIT D 5000", "RENTAL_CASH C 5000");

		act(sender, id, "count", "{\"amount\":\"5000\"}").andExpect(status().isForbidden());
		act(manager, id, "count", "{\"amount\":\"5000\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
		act(manager, id, "count", "{\"amount\":\"5000\"}").andExpect(status().isConflict());
		position(satara, "5000.00", "0.00", "5000.00", "0.00");
		assertThat(posted("BRANCH_CASH_ARRIVED", id)).containsExactlyInAnyOrder("BRANCH_CASH D 5000", "CASH_IN_TRANSIT C 5000");
		as(manager, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.opening.amount").value("0.00"))
			.andExpect(jsonPath("$.cashIn.amount").value("5000.00")).andExpect(jsonPath("$.closing.amount").value("5000.00"))
			.andExpect(jsonPath("$.lines", hasSize(1))).andExpect(jsonPath("$.lines[0].balance.amount").value("5000.00"));
		reconciles();
	}

	@Test
	void approvedCashIsPromisedAndCannotBePromisedAgain() throws Exception {
		opening("1000");
		String first = id(ask(manager, "EXPENSE", satara, "700", ",\"category\":\"OFFICE\""));
		String second = id(ask(manager, "EXPENSE", satara, "700", ",\"category\":\"TRAVEL\""));
		act(approver, first, "approve", "{}").andExpect(status().isOk());
		position(satara, "1000.00", "700.00", "300.00", "0.00");
		act(approver, second, "approve", "{}").andExpect(status().isUnprocessableContent());
		act(manager, first, "send", "{}").andExpect(status().isBadRequest());
		act(manager, first, "send", "{\"reference\":\"Bill 7\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("COMPLETED"));
		assertThat(posted("BRANCH_EXPENSE", first)).containsExactlyInAnyOrder("BRANCH_EXPENSES D 700", "BRANCH_CASH C 700");
		position(satara, "300.00", "0.00", "300.00", "0.00");

		act(approver, second, "reject", "{}").andExpect(status().isBadRequest());
		act(approver, second, "reject", "{\"note\":\"No cash\"}").andExpect(status().isOk());
		act(manager, second, "cancel", null).andExpect(status().isConflict());
	}

	@Test
	void aWrongCountWaitsForHeadOffice() throws Exception {
		opening("3000");
		limit(pune, "2500");
		Account other = branchStaff("BRANCH_MANAGER", pune);
		String over = id(ask(manager, "TRANSFER", satara, "2600", ",\"otherBranchId\":\"" + pune + "\""));
		act(approver, over, "approve", "{}").andExpect(status().isUnprocessableContent());
		String shortfall = sent("1000");
		String lost = sent("1000");
		act(manager, shortfall, "count", "{\"amount\":\"1000\"}").andExpect(status().isForbidden());
		act(other, shortfall, "count", "{\"amount\":\"900\"}").andExpect(status().isBadRequest());
		act(other, shortfall, "count", "{\"amount\":\"900\",\"note\":\"One bundle short\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("MISMATCH"));
		act(other, lost, "count", "{\"amount\":\"0\",\"note\":\"Never came\"}").andExpect(status().isOk());
		position(pune, "0.00", "0.00", "0.00", "2000.00");
		reconciles();

		act(other, shortfall, "resolve", "{\"returned\":false,\"arrived\":\"900\",\"note\":\"x\"}").andExpect(status().isForbidden());
		act(approver, shortfall, "resolve", "{\"returned\":false,\"note\":\"Agreed\"}").andExpect(status().isBadRequest());
		act(approver, shortfall, "resolve", "{\"returned\":false,\"arrived\":\"900\",\"note\":\"Agreed\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("COMPLETED"));
		assertThat(posted("BRANCH_CASH_ARRIVED", shortfall)).containsExactlyInAnyOrder("BRANCH_CASH D 900",
				"CASH_DIFFERENCES D 100", "CASH_IN_TRANSIT C 1000");
		act(approver, lost, "resolve", "{\"returned\":true,\"note\":\"The car turned back\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RETURNED"));
		position(pune, "900.00", "0.00", "900.00", "0.00");
		position(satara, "2000.00", "0.00", "2000.00", "0.00");
		reconciles();
	}

	@Test
	void aDepositIsInTransitUntilAccountsFindItInTheBank() throws Exception {
		opening("1000");
		String slip = ",\"bankAccountId\":\"" + bank + "\",\"reference\":\"SLIP-1\"";
		ask(manager, "BANK_DEPOSIT", satara, "400", ",\"bankAccountId\":\"" + bank + "\"").andExpect(status().isBadRequest());
		ask(manager, "BANK_DEPOSIT", satara, "1400", slip).andExpect(status().isUnprocessableContent());
		String id = id(ask(manager, "BANK_DEPOSIT", satara, "400", slip));
		ask(manager, "BANK_DEPOSIT", satara, "400", slip.toLowerCase().replace("bankaccountid", "bankAccountId"))
			.andExpect(status().isConflict());
		position(satara, "600.00", "0.00", "600.00", "0.00");
		act(manager, id, "count", "{\"amount\":\"400\"}").andExpect(status().isForbidden());
		act(sender, id, "count", "{\"amount\":\"400\"}").andExpect(status().isForbidden());
		act(accounts, id, "count", "{\"amount\":\"400\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
		assertThat(posted("BRANCH_CASH_ARRIVED", id)).containsExactlyInAnyOrder("RENTAL_CASH D 400", "CASH_IN_TRANSIT C 400");
		reconciles();
	}

	@Test
	void theSameNotesAreNeverSpentOrPromisedTwice() throws Exception {
		opening("1000");
		// Five deposits of 400 at once: two fit.
		List<Integer> deposits = together(5, i -> ask(manager, "BANK_DEPOSIT", satara, "400",
				",\"bankAccountId\":\"" + bank + "\",\"reference\":\"S-" + i + "\""));
		assertThat(deposits).filteredOn(s -> s == 201).hasSize(2);
		assertThat(deposits).filteredOn(s -> s == 422).hasSize(3);
		position(satara, "200.00", "0.00", "200.00", "0.00");

		// Two approvals of 150 each at once: one fits.
		List<String> asked = List.of(id(ask(manager, "EXPENSE", satara, "150", ",\"category\":\"OFFICE\"")),
				id(ask(manager, "EXPENSE", satara, "150", ",\"category\":\"OFFICE\"")));
		assertThat(together(2, i -> act(approver, asked.get(i), "approve", "{}"))).containsExactlyInAnyOrder(200, 422);
		// Paying the approved one five times at once pays it once.
		String approved = jdbc.queryForObject(
				"SELECT id::text FROM cash_movements WHERE from_branch_id = ?::uuid AND status = 'APPROVED'", String.class, satara);
		assertThat(together(5, i -> act(manager, approved, "send", "{\"reference\":\"B1\"}")))
			.containsExactlyInAnyOrder(200, 409, 409, 409, 409);
		position(satara, "50.00", "0.00", "50.00", "0.00");
		reconciles();
	}

	@Test
	void aRepeatedRequestIsMadeOnce() throws Exception {
		opening("1000");
		String key = UUID.randomUUID().toString();
		String body = body("BANK_DEPOSIT", satara, "100", ",\"bankAccountId\":\"" + bank + "\",\"reference\":\"R-1\"");
		List<Integer> all = together(4, i -> as(manager, post(MOVEMENTS).header("Idempotency-Key", key), body));
		assertThat(all).containsOnly(201);
		as(manager, post(MOVEMENTS).header("Idempotency-Key", key), body).andExpect(status().isCreated());
		as(manager, post(MOVEMENTS), body).andExpect(status().isBadRequest());
		position(satara, "900.00", "0.00", "900.00", "0.00");
	}

	@Test
	void anotherBranchsCashIsHiddenAndOnlyOnesOwnIsHandled() throws Exception {
		opening("1000");
		Account other = branchStaff("BRANCH_MANAGER", pune);
		Account clerk = branchStaff("BRANCH_FINANCE_EXECUTIVE", satara);
		String expense = id(ask(manager, "EXPENSE", satara, "100", ",\"category\":\"OFFICE\""));
		act(approver, expense, "approve", "{}").andExpect(status().isOk());

		as(other, get(CASH)).andExpect(jsonPath("$[*].branchId", contains(pune)));
		as(other, get(CASH + "/{id}/book", satara)).andExpect(status().isNotFound());
		as(other, get(MOVEMENTS + "?branchId=" + satara)).andExpect(jsonPath("$.content", hasSize(0)));
		as(other, get(MOVEMENTS)).andExpect(jsonPath("$.content", hasSize(0)));
		act(other, expense, "send", "{\"reference\":\"B\"}").andExpect(status().isNotFound());
		act(other, expense, "cancel", null).andExpect(status().isNotFound());
		act(other, expense, "count", "{\"amount\":\"1\"}").andExpect(status().isNotFound());
		ask(other, "EXPENSE", satara, "1", ",\"category\":\"OFFICE\"").andExpect(status().isNotFound());

		as(clerk, get(CASH + "/{id}/book", satara)).andExpect(status().isOk());
		ask(clerk, "EXPENSE", satara, "1", ",\"category\":\"OFFICE\"").andExpect(status().isForbidden());
		// Head Office does not act for the branch, whoever it is.
		ask(sender, "EXPENSE", satara, "1", ",\"category\":\"OFFICE\"").andExpect(status().isForbidden());
		act(admin, expense, "send", "{\"reference\":\"B\"}").andExpect(status().isForbidden());
		as(manager, put(CASH + "/{id}/settings", satara), "{\"limit\":\"9\"}").andExpect(status().isForbidden());
		as(approver, get(CASH)).andExpect(jsonPath("$[*].branchId", hasItem(pune)));
		// A branch with cash or unfinished movements stays active.
		as(admin, post("/api/v1/admin/branches/{id}/deactivate", satara)).andExpect(status().is4xxClientError());
		assertThat(jdbc.queryForObject("SELECT active FROM branches WHERE id = ?::uuid", Boolean.class, satara)).isTrue();
	}

	@Test
	void theTaskListShowsEachStepToWhoeverDoesIt() throws Exception {
		opening("500");
		String id = id(ask(manager, "EXPENSE", satara, "100", ",\"category\":\"OFFICE\""));
		tasks(approver).andExpect(jsonPath("$[*].key", hasItem("branch-cash-approve")));
		tasks(manager).andExpect(jsonPath("$[*].key", not(hasItem("branch-cash-approve"))));
		act(approver, id, "approve", "{}").andExpect(status().isOk());
		tasks(manager).andExpect(jsonPath("$[*].key", hasItem("branch-cash-send")));
		act(manager, id, "send", "{\"reference\":\"B\"}").andExpect(status().isOk());
		tasks(manager).andExpect(jsonPath("$[*].key", not(hasItem("branch-cash-send"))));
	}

	@Test
	void theBookCannotBeRewritten() throws Exception {
		opening("500");
		assertThatThrownBy(() -> jdbc.update("UPDATE branch_cash_entries SET amount = 1 WHERE branch_id = ?::uuid", satara))
			.isInstanceOf(Exception.class);
		assertThatThrownBy(() -> jdbc.update("DELETE FROM branch_cash_entries WHERE branch_id = ?::uuid", satara))
			.isInstanceOf(Exception.class);
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO branch_cash_entries (branch_id, seq, day, kind, cash_in, amount, balance_after, currency, reference,
				                                 particulars, created_by, created_at)
				SELECT branch_id, seq + 1, day, kind, TRUE, 10, balance_after + 11, currency, 'X', 'X', created_by, now()
				FROM branch_cash_entries WHERE branch_id = ?::uuid""", satara)).hasMessageContaining("does not follow");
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

	/** Cash found at Satara when its book was opened. */
	private void opening(String amount) throws Exception {
		act(approver, id(ask(manager, "ADJUSTMENT", satara, amount, ",\"cashIn\":true")), "approve", "{}")
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
	}

	private String sent(String amount) throws Exception {
		String id = id(ask(manager, "TRANSFER", satara, amount, ",\"otherBranchId\":\"" + pune + "\""));
		act(approver, id, "approve", "{}").andExpect(status().isOk());
		act(manager, id, "send", "{}").andExpect(status().isOk());
		return id;
	}

	private void limit(String branch, String amount) throws Exception {
		as(approver, put(CASH + "/{id}/settings", branch), "{\"limit\":\"" + amount + "\"}").andExpect(status().isNoContent());
	}

	private String bankSource() {
		return "{\"bankAccountId\":\"" + bank + "\",\"reference\":\"CHQ-9\"}";
	}

	private static String body(String kind, String branch, String amount, String more) {
		return "{\"kind\":\"%s\",\"branchId\":\"%s\",\"amount\":\"%s\",\"reason\":\"Needed\"%s}".formatted(kind, branch, amount, more);
	}

	private ResultActions ask(Account actor, String kind, String branch, String amount, String more) throws Exception {
		return as(actor, post(MOVEMENTS).header("Idempotency-Key", UUID.randomUUID().toString()), body(kind, branch, amount, more));
	}

	private ResultActions act(Account actor, String id, String action, String body) throws Exception {
		return as(actor, post(MOVEMENTS + "/{id}/" + action, id), body == null ? "" : body);
	}

	private ResultActions tasks(Account viewer) throws Exception {
		return as(viewer, get("/api/v1/admin/dashboard/tasks"));
	}

	private static String id(ResultActions created) throws Exception {
		return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	private void position(String branch, String onHand, String reserved, String free, String arriving) throws Exception {
		as(admin, get(CASH + "/{id}/book", branch)).andExpect(jsonPath("$.position.onHand.amount").value(onHand))
			.andExpect(jsonPath("$.position.reserved.amount").value(reserved))
			.andExpect(jsonPath("$.position.free.amount").value(free))
			.andExpect(jsonPath("$.position.arriving.amount").value(arriving));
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
