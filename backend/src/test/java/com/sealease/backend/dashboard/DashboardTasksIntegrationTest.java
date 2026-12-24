package com.sealease.backend.dashboard;

import com.jayway.jsonpath.JsonPath;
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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * "Needs your attention": staff see only work they may do, counted without what a colleague holds. The database is
 * shared with other tests, so counts are compared before and after.
 */
@IntegrationTest
class DashboardTasksIntegrationTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private TestApi api;
	private InvestorFixtures investors;

	@BeforeEach
	void setUp() {
		api = new TestApi(mvc, jdbc);
		investors = new InvestorFixtures(mvc, jdbc, api);
	}

	@Test
	void aWithdrawalMovesFromTheOfficerToThePayoutOperator() throws Exception {
		Account officer = api.staff("WITHDRAWAL_OFFICER");
		Account colleague = api.staff("WITHDRAWAL_OFFICER");
		Account operator = api.staff("WITHDRAWAL_EXECUTIVE", "PAYOUT_EXECUTIVE");
		long review = count(officer, "withdrawals-review");
		long pay = count(operator, "withdrawals-pay");
		long record = count(operator, "payouts-record");
		assertThat(keys(operator)).doesNotContain("withdrawals-review", "withdrawals-approve", "bank-payments");

		String id = submittedWithdrawal();
		assertThat(count(officer, "withdrawals-review")).isEqualTo(review + 1);

		// Once a colleague holds it, it is no longer waiting for this officer.
		act(colleague, id, "review");
		assertThat(count(officer, "withdrawals-review")).isEqualTo(review);
		assertThat(count(colleague, "withdrawals-review")).isEqualTo(review + 1);
		assertThat(mine(colleague, "withdrawals-review")).isEqualTo(1);

		// Forwarded, it waits for an approver, never the colleague who reviewed it.
		long approve = count(officer, "withdrawals-approve");
		long own = count(colleague, "withdrawals-approve");
		forward(colleague, id);
		assertThat(count(officer, "withdrawals-approve")).isEqualTo(approve + 1);
		assertThat(count(colleague, "withdrawals-approve")).isEqualTo(own);
		act(officer, id, "approve");
		assertThat(count(operator, "withdrawals-pay")).isEqualTo(pay + 1);
		mvc.perform(post("/api/v1/admin/withdrawals/initiate-payment").header(HttpHeaders.AUTHORIZATION, operator.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"withdrawalIds\":[\"" + id + "\"]}"))
			.andExpect(status().isOk());
		assertThat(count(operator, "withdrawals-pay")).isEqualTo(pay);
		assertThat(count(operator, "payouts-record")).isEqualTo(record + 1);
	}

	@Test
	void aSecondApprovalIsNotOfferedToWhoeverGaveTheFirst() throws Exception {
		Account officer = api.staff("WITHDRAWAL_OFFICER");
		Account second = api.staff("WITHDRAWAL_OFFICER");
		long before = count(second, "withdrawals-approve");
		long own = count(officer, "withdrawals-approve");
		jdbc.update("UPDATE withdrawal_settings SET dual_approval_threshold = 50 WHERE id = 1");
		try {
			String id = submittedWithdrawal();
			Account reviewer = api.staff("HO_WITHDRAWAL_EXECUTIVE");
			act(reviewer, id, "review");
			forward(reviewer, id);
			act(officer, id, "approve");
		}
		finally {
			jdbc.update("UPDATE withdrawal_settings SET dual_approval_threshold = NULL WHERE id = 1");
		}
		assertThat(count(second, "withdrawals-approve")).isEqualTo(before + 1);
		assertThat(count(officer, "withdrawals-approve")).isEqualTo(own);
	}

	@Test
	void theWithdrawalExecutiveAndTheFinanceManagerSeeOnlyTheirOwnHalf() throws Exception {
		Account executive = api.staff("HO_WITHDRAWAL_EXECUTIVE");
		Account manager = api.staff("HO_FINANCE_MANAGER");
		long review = count(executive, "withdrawals-review");
		long heldInReview = count(executive, "withdrawals-hold");
		long heldForApproval = count(manager, "withdrawals-hold");
		String id = submittedWithdrawal();
		assertThat(count(executive, "withdrawals-review")).isEqualTo(review + 1);
		assertThat(keys(executive)).doesNotContain("withdrawals-approve", "withdrawals-pay");
		assertThat(keys(manager)).doesNotContain("withdrawals-review", "withdrawals-pay");

		act(executive, id, "review");
		hold(executive, id);
		assertThat(count(executive, "withdrawals-hold")).isEqualTo(heldInReview + 1);
		assertThat(count(manager, "withdrawals-hold")).isEqualTo(heldForApproval);
		act(executive, id, "resume");
		forward(executive, id);
		hold(manager, id);
		assertThat(count(executive, "withdrawals-hold")).isEqualTo(heldInReview);
		assertThat(count(manager, "withdrawals-hold")).isEqualTo(heldForApproval + 1);
	}

	@Test
	void aPaymentExecutiveSeesOnlyPaymentsTheInvestorHasSent() throws Exception {
		Account officer = api.staff("PAYMENT_EXECUTIVE");
		long before = count(officer, "bank-payments");
		Account investor = investors.approvedInvestor();
		UUID company = api.companyBankAccount();
		String order = investors.placeOrder(investor, new OfferingFixtures(mvc, api.admin()).plan(), 1);
		String payment = JsonPath.read(mvc.perform(post("/api/v1/orders/{id}/payments", order)
				.header(HttpHeaders.AUTHORIZATION, investor.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
				.contentType(MediaType.APPLICATION_JSON).content("{\"method\":\"BANK_TRANSFER\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		assertThat(count(officer, "bank-payments")).isEqualTo(before);

		mvc.perform(post("/api/v1/payments/{id}/deposit", payment).header(HttpHeaders.AUTHORIZATION, investor.bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"companyBankAccountId\":\"" + company + "\",\"mode\":\"ONLINE\",\"reference\":\"UTR"
						+ System.nanoTime() + "\"}"))
			.andExpect(status().isOk());
		assertThat(count(officer, "bank-payments")).isEqualTo(before + 1);
		assertThat(keys(officer)).allMatch(key -> key.endsWith("-payments"));
	}

	@Test
	void investorsAndViewersHaveNoTasks() throws Exception {
		assertThat(keys(api.register())).isEmpty();
		submittedWithdrawal();
		assertThat(keys(api.staff("COMPLIANCE_AUDITOR"))).isEmpty();
	}

	@Test
	void theWithdrawalOfficerDecidesWithdrawalsButCannotPayOrTouchTheLedger() throws Exception {
		Account officer = api.staff("WITHDRAWAL_OFFICER");
		assertThat(jdbc.queryForList("""
				SELECT p.code FROM role_permissions rp JOIN roles r ON r.id = rp.role_id JOIN permissions p ON p.id = rp.permission_id
				WHERE r.name = 'WITHDRAWAL_OFFICER'""", String.class))
			.containsExactlyInAnyOrder("WITHDRAWAL_VIEW", "WITHDRAWAL_REVIEW", "WITHDRAWAL_APPROVE", "WITHDRAWAL_REJECT");
		mvc.perform(post("/api/v1/admin/ledger/adjustments").header(HttpHeaders.AUTHORIZATION, officer.bearer())
				.header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
				.content(adjustment(officer.id())))
			.andExpect(status().isForbidden());
		mvc.perform(post("/api/v1/admin/withdrawals/initiate-payment").header(HttpHeaders.AUTHORIZATION, officer.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"withdrawalIds\":[\"" + UUID.randomUUID() + "\"]}"))
			.andExpect(status().isForbidden());
	}

	// ------------------------------------------------------------------------------------------- helpers

	private void hold(Account staff, String id) throws Exception {
		mvc.perform(post("/api/v1/admin/withdrawals/{id}/hold", id).header(HttpHeaders.AUTHORIZATION, staff.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Checking\"}"))
			.andExpect(status().isOk());
	}

	private void forward(Account staff, String id) throws Exception {
		mvc.perform(post("/api/v1/admin/withdrawals/{id}/review/forward", id).header(HttpHeaders.AUTHORIZATION, staff.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isOk());
	}

	private String submittedWithdrawal() throws Exception {
		Account investor = investors.approvedInvestor();
		investors.ensureVerifiedBankAccount(investor);
		mvc.perform(post("/api/v1/admin/ledger/adjustments").header(HttpHeaders.AUTHORIZATION, api.admin().bearer())
				.header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
				.content(adjustment(investor.id())))
			.andExpect(status().isCreated());
		return JsonPath.read(mvc.perform(post("/api/v1/withdrawals").header(HttpHeaders.AUTHORIZATION, investor.bearer())
				.header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"balance\":\"RENT_BANK\",\"amount\":\"100\",\"password\":\"" + TestApi.PASSWORD + "\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	private static String adjustment(UUID userId) {
		return """
				{"userId":"%s","currency":"INR","direction":"CREDIT","amount":"1000","reason":"Test funding","balance":"RENT_BANK"}"""
			.formatted(userId);
	}

	private void act(Account staff, String id, String action) throws Exception {
		mvc.perform(post("/api/v1/admin/withdrawals/{id}/" + action, id).header(HttpHeaders.AUTHORIZATION, staff.bearer()))
			.andExpect(status().isOk());
	}

	private String tasks(Account viewer) throws Exception {
		return mvc.perform(get("/api/v1/admin/dashboard/tasks").header(HttpHeaders.AUTHORIZATION, viewer.bearer()))
			.andExpect(status().isOk()).andExpect(jsonPath("$").isArray()).andReturn().getResponse().getContentAsString();
	}

	private List<String> keys(Account viewer) throws Exception {
		return JsonPath.read(tasks(viewer), "$[*].key");
	}

	private long count(Account viewer, String key) throws Exception {
		return figure(viewer, key, "count");
	}

	private long mine(Account viewer, String key) throws Exception {
		return figure(viewer, key, "mine");
	}

	/** Zero when the kind of task is left out. */
	private long figure(Account viewer, String key, String field) throws Exception {
		List<Number> found = JsonPath.read(tasks(viewer), "$[?(@.key == '" + key + "')]." + field);
		return found.isEmpty() ? 0 : found.getFirst().longValue();
	}

}
