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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A day's cash counted against the book: a closed day is locked, and a difference is settled only by Head Office. */
@IntegrationTest
class DayClosingIntegrationTest {

	private static final String CASH = "/api/v1/admin/branch-cash";
	private static final String MOVEMENTS = CASH + "/movements";
	private static final String CLOSINGS = CASH + "/closings";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private TestApi api;
	private Account admin;
	private Account approver;
	private Account accounts;
	private Account manager;
	private String satara;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		admin = api.admin();
		approver = api.staff("HO_FINANCE_MANAGER");
		accounts = api.staff("HO_ACCOUNTS_EXECUTIVE");
		satara = BranchIntegrationTest.createBranch(mvc, admin, "Satara");
		manager = branchStaff("BRANCH_MANAGER", satara);
	}

	@Test
	void aDayThatAgreesIsClosedLockedAndAccepted() throws Exception {
		opening("1250.50");
		close(branchStaff("BRANCH_RELATIONSHIP_MANAGER", satara), today(), "1250.50", 2, "50.50", null).andExpect(status().isForbidden());
		close(admin, today(), "1250.50", 2, "50.50", null).andExpect(status().isForbidden());
		// Four at once: one closing.
		assertThat(together(4, i -> close(manager, today(), "1250.50", 2, "250.50", null))).containsOnly(200);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM branch_day_closings WHERE branch_id = ?::uuid", Integer.class, satara)).isEqualTo(1);
		close(manager, today(), "1250.50", 1, "0", "Again").andExpect(status().isConflict());

		as(approver, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.position.closingDay").doesNotExist());
		as(approver, post(MOVEMENTS + "/{id}/approve", id(ask(manager, "ADJUSTMENT", satara, "5", ",\"cashIn\":true"))), "{}")
			.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.message").value(containsString("closed")));
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO branch_cash_entries (branch_id, seq, day, kind, cash_in, amount, balance_after, currency, reference, particulars,
				                                 movement_id, created_by, created_at)
				SELECT branch_id, seq + 1, day, kind, TRUE, 1, balance_after + 1, currency, 'X', 'X', movement_id, created_by, now()
				FROM branch_cash_entries WHERE branch_id = ?::uuid""", satara)).hasMessageContaining("is closed");

		String closing = closing();
		as(manager, get(CLOSINGS)).andExpect(jsonPath("$.content[0].can", hasSize(0)));
		decide(manager, closing, "accept", "").andExpect(status().isForbidden());
		as(accounts, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[*].key", hasItem("branch-day-review")));
		decide(approver, closing, "settle", "x").andExpect(status().isConflict());
		decide(accounts, closing, "accept", "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
		decide(accounts, closing, "accept", "").andExpect(status().isConflict());
	}

	@Test
	void aDifferenceIsExplainedKeptOpenAndSettledInTheBook() throws Exception {
		opening("1000");
		close(manager, today(), "1000", 1, "0", null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString("500")));
		close(manager, today(), "1000", 1, "0", "A bundle is missing").andExpect(status().isOk())
			.andExpect(jsonPath("$.difference.amount").value("-500.00"));
		String closing = closing();
		// Nothing changed by itself.
		onHand("1000.00", "-500.00");
		decide(accounts, closing, "accept", "").andExpect(status().isConflict());
		decide(accounts, closing, "settle", "Seen").andExpect(status().isForbidden());
		as(approver, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[*].key", hasItem("branch-day-difference")));
		decide(approver, closing, "settle", "").andExpect(status().isBadRequest());
		assertThat(together(2, i -> decide(approver, closing, "settle", "Confirmed missing"))).containsExactlyInAnyOrder(200, 409);
		onHand("500.00", "0.00");
		String movement = jdbc.queryForObject("SELECT movement_id::text FROM branch_day_closings WHERE id = ?::uuid", String.class, closing);
		assertThat(posted("BRANCH_CASH_ADJUSTMENT", movement)).containsExactlyInAnyOrder("CASH_DIFFERENCES D 500", "BRANCH_CASH C 500");
		// The closed day keeps its own figures; the correction belongs to the next one.
		as(approver, get(CASH + "/{id}/book", satara).param("day", today())).andExpect(jsonPath("$.closing.amount").value("1000.00"));
		decide(approver, closing, "reopen", "x").andExpect(status().isConflict());
		reconciles();
	}

	@Test
	void missingCashCannotBeSpentWhileNobodySettledIt() throws Exception {
		opening("1000");
		// Approved while all of it was there.
		String early = id(ask(manager, "EXPENSE", satara, "600", ",\"category\":\"OFFICE\"").andExpect(status().isCreated()));
		as(approver, post(MOVEMENTS + "/{id}/approve", early), "{}").andExpect(status().isOk());
		dayBack();
		close(manager, yesterday(), "1000", 1, "0", "A bundle is missing").andExpect(status().isOk());

		as(admin, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.position.onHand.amount").value("1000.00"))
			.andExpect(jsonPath("$.position.free.amount").value("-100.00"));
		as(manager, post(MOVEMENTS + "/{id}/send", early), "{\"reference\":\"B-1\"}").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString("counted as missing")));
		as(approver, post(MOVEMENTS + "/{id}/reject", early), "{\"note\":\"Not enough\"}").andExpect(status().isOk());
		ask(manager, "EXPENSE", satara, "501", ",\"category\":\"OFFICE\"").andExpect(status().isUnprocessableContent());
		ask(manager, "EXPENSE", satara, "500", ",\"category\":\"OFFICE\"").andExpect(status().isCreated());

		// Settled, it is out of the book, and not taken off twice.
		decide(approver, closing(), "settle", "Confirmed missing").andExpect(status().isOk());
		as(admin, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.position.onHand.amount").value("500.00"))
			.andExpect(jsonPath("$.position.free.amount").value("500.00"));
		reconciles();
	}

	@Test
	void anOpenDayBeforeTodayStopsCashUntilItIsClosed() throws Exception {
		opening("1000");
		dayBack();
		String waiting = id(ask(manager, "ADJUSTMENT", satara, "100", ",\"cashIn\":true"));
		as(approver, post(MOVEMENTS + "/{id}/approve", waiting), "{}").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString("first close")));
		as(manager, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[*].key", hasItem("branch-day-overdue")));
		close(manager, today(), "1000", 2, "0", null).andExpect(status().isConflict());
		close(manager, yesterday(), "900", 2, "0", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(containsString("count again")));
		close(manager, yesterday(), "1000", 1, "0", "Missing").andExpect(status().isOk());
		as(approver, post(MOVEMENTS + "/{id}/approve", waiting), "{}").andExpect(status().isOk());

		// The same missing notes are not reported a second time, and are corrected once.
		close(manager, today(), "1100", 1, "100", null).andExpect(status().isOk()).andExpect(jsonPath("$.carried.amount").value("-500.00"))
			.andExpect(jsonPath("$.difference.amount").value("0.00"));
		String first = jdbc.queryForObject("SELECT id::text FROM branch_day_closings WHERE branch_id = ?::uuid AND difference <> 0",
				String.class, satara);
		decide(approver, first, "settle", "Confirmed").andExpect(status().isOk());
		onHand("600.00", "0.00");
	}

	@Test
	void everyDayIsClosedAlsoWithoutCashAndTheFinanceExecutiveMayDoIt() throws Exception {
		Account clerk = branchStaff("BRANCH_FINANCE_EXECUTIVE", satara);
		// Nothing to close before the first cash.
		as(clerk, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[?(@.key=='branch-day-overdue')]", hasSize(0)));
		opening("1000");
		dayBack();
		dayBack();
		String first = java.time.LocalDate.parse(yesterday()).minusDays(1).toString();
		as(clerk, get("/api/v1/admin/dashboard/tasks")).andExpect(jsonPath("$[*].key", hasItem("branch-day-overdue")));
		as(clerk, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.position.closes").value(true))
			.andExpect(jsonPath("$.position.operates").value(false)).andExpect(jsonPath("$.position.closingDay").value(first));
		close(clerk, yesterday(), "1000", 2, "0", null).andExpect(status().isConflict());
		close(clerk, first, "1000", 1, "0", "A bundle is missing").andExpect(status().isOk());

		// Yesterday had no cash, and is closed all the same before anything else happens.
		String waiting = id(ask(manager, "ADJUSTMENT", satara, "100", ",\"cashIn\":true"));
		as(approver, post(MOVEMENTS + "/{id}/approve", waiting), "{}").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString("first close")));
		as(approver, get(CASH + "/days").param("day", yesterday())).andExpect(jsonPath("$.branches[?(@.branchId=='" + satara + "')].status", contains("OPEN")));
		// Head Office need not wait for the branch: the correction goes on the first open day.
		decide(approver, closing(), "settle", "Confirmed missing").andExpect(status().isOk());
		as(clerk, get(CASH + "/{id}/book", satara).param("day", yesterday())).andExpect(jsonPath("$.closing.amount").value("500.00"));
		close(clerk, yesterday(), "500", 1, "0", null).andExpect(status().isOk()).andExpect(jsonPath("$.cashOut.amount").value("500.00"));
		as(approver, post(MOVEMENTS + "/{id}/approve", waiting), "{}").andExpect(status().isOk());
		reconciles();

		// A branch that is switched off has no more days to close.
		close(manager, today(), "600", 1, "100", null).andExpect(status().isOk());
		jdbc.update("UPDATE branches SET active = FALSE WHERE id = ?::uuid", satara);
		as(manager, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.position.closingOverdue").value(false));
	}

	@Test
	void onlyHeadOfficeReopensAndOnlyWhileNothingFollowed() throws Exception {
		opening("500");
		close(manager, today(), "500", 0, "500", null).andExpect(status().isOk());
		String closing = closing();
		decide(manager, closing, "reopen", "Mistake").andExpect(status().isForbidden());
		decide(accounts, closing, "reopen", "Mistake").andExpect(status().isForbidden());
		decide(approver, closing, "reopen", "").andExpect(status().isBadRequest());
		decide(approver, closing, "reopen", "An expense was forgotten").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REOPENED"));
		opening("500");
		close(manager, today(), "1000", 2, "0", null).andExpect(status().isOk());
		as(manager, get(CLOSINGS)).andExpect(jsonPath("$.content", hasSize(2)));
		assertThatThrownBy(() -> jdbc.update("UPDATE branch_day_closings SET coins = 1 WHERE id = ?::uuid", closing))
			.hasMessageContaining("cannot be changed");
	}

	@Test
	void anotherBranchsClosingsAreHidden() throws Exception {
		opening("500");
		close(manager, today(), "500", 1, "0", null).andExpect(status().isOk());
		Account other = branchStaff("BRANCH_MANAGER", BranchIntegrationTest.createBranch(mvc, admin, "Pune"));
		as(other, get(CLOSINGS)).andExpect(jsonPath("$.content", hasSize(0)));
		as(other, get(CLOSINGS).param("branchId", satara)).andExpect(jsonPath("$.content", hasSize(0)));
		close(other, today(), "500", 1, "0", null).andExpect(status().isNotFound());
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

	private void opening(String amount) throws Exception {
		as(approver, post(MOVEMENTS + "/{id}/approve", id(ask(manager, "ADJUSTMENT", satara, amount, ",\"cashIn\":true"))), "{}")
			.andExpect(status().isOk());
	}

	/** @param fives how many notes of 500 */
	private ResultActions close(Account actor, String day, String expected, int fives, String coins, String explanation) throws Exception {
		return as(actor, post(CASH + "/{id}/closings", satara), """
				{"day":"%s","expected":"%s","notes":[%d,0,0,0,0,0],"coins":"%s","explanation":%s}""".formatted(day, expected, fives, coins,
				explanation == null ? "null" : "\"" + explanation + "\""));
	}

	private ResultActions decide(Account actor, String closing, String step, String note) throws Exception {
		return as(actor, post(CLOSINGS + "/{id}/" + step, closing), "{\"note\":\"" + note + "\"}");
	}

	private String closing() {
		return jdbc.queryForObject("SELECT id::text FROM branch_day_closings WHERE branch_id = ?::uuid AND status = 'SUBMITTED'",
				String.class, satara);
	}

	private void onHand(String amount, String unsettled) throws Exception {
		as(admin, get(CASH + "/{id}/book", satara)).andExpect(jsonPath("$.position.onHand.amount").value(amount))
			.andExpect(jsonPath("$.position.unsettled.amount").value(unsettled));
	}

	private String today() throws Exception {
		return JsonPath.read(as(admin, get(CASH + "/{id}/book", satara)).andReturn().getResponse().getContentAsString(), "$.today");
	}

	private String yesterday() throws Exception {
		return java.time.LocalDate.parse(today()).minusDays(1).toString();
	}

	/** As if what is in the book happened yesterday. */
	private void dayBack() {
		jdbc.execute("ALTER TABLE branch_cash_entries DISABLE TRIGGER branch_cash_entries_immutable");
		jdbc.update("UPDATE branch_cash_entries SET day = day - 1 WHERE branch_id = ?::uuid", satara);
		jdbc.execute("ALTER TABLE branch_cash_entries ENABLE TRIGGER branch_cash_entries_immutable");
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
