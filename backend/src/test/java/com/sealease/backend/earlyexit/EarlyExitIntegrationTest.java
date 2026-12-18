package com.sealease.backend.earlyexit;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.earning.service.PayoutService;
import com.sealease.backend.referral.service.ReferralService;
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

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Early exit: the investor asks, support hands the ticket to finance, finance offers a settlement, the investor accepts
 * (the investment ends, a withdrawal pays the amount) or declines (it carries on). Meanwhile the investment's returns
 * and the uplines' commission on them are held back.
 */
@IntegrationTest
class EarlyExitIntegrationTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private PayoutService payouts;

	@Autowired
	private ReferralService referrals;

	private TestApi api;
	private InvestorFixtures investors;
	private OfferingFixtures offerings;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		investors = new InvestorFixtures(mvc, jdbc, api);
		offerings = new OfferingFixtures(mvc, api.admin());
	}

	@Test
	void anAcceptedExitEndsTheInvestmentAndPaysTheSettlementByAWithdrawal() throws Exception {
		Account upline = network(investors.approvedInvestor());
		Account investor = investors.approve(api.register(referrals.codeOf(upline.id())));
		UUID holding = runningForAMonth(investor);

		String exit = request(investor, holding).andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("REQUESTED"))
			.andReturn().getResponse().getContentAsString();
		UUID exitId = UUID.fromString(JsonPath.read(exit, "$.id"));
		UUID ticket = UUID.fromString(JsonPath.read(exit, "$.ticketId"));
		assertThat(jdbc.queryForObject("SELECT related_id FROM support_tickets WHERE id = ?", UUID.class, ticket))
			.isEqualTo(holding);
		request(investor, holding).andExpect(status().isConflict());

		// Held back: the month that has passed is not credited, and the upline earns nothing on it.
		payouts.creditDue();
		assertThat(rentCredits(holding)).isZero();
		assertThat(earnedBy(upline)).isZero();

		// Finance offers only once support has handed the ticket over, and only while working on it.
		Account finance = api.staff("FINANCE");
		offer(finance, exitId, "45000").andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString("hands this ticket to finance")));
		staff(api.staff("SUPPORT"), "/api/v1/admin/support/tickets/{id}/team", ticket, "{\"team\":\"FINANCE\"}")
			.andExpect(status().isOk());
		offer(finance, exitId, "45000").andExpect(status().isUnprocessableContent());
		staff(finance, "/api/v1/admin/support/tickets/{id}/assign", ticket, "{\"assigneeId\":\"" + finance.id() + "\"}")
			.andExpect(status().isOk());
		mvc.perform(get("/api/v1/admin/support/tickets/{id}/early-exit", ticket).header(HttpHeaders.AUTHORIZATION, finance.bearer()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REQUESTED"));
		offer(finance, exitId, "40000").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OFFERED"));
		// Revised before the investor decides.
		offer(finance, exitId, "45000").andExpect(status().isOk()).andExpect(jsonPath("$.offer.amount").value("45000.00"));
		mvc.perform(get("/api/v1/early-exits").header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(jsonPath("$[0].offer.amount").value("45000.00"))
			.andExpect(jsonPath("$[0].status").value("OFFERED"));

		// Someone else cannot accept it; a wrong password changes nothing.
		accept(api.register(), exitId, TestApi.PASSWORD).andExpect(status().isNotFound());
		accept(investor, exitId, "Wrong-Password-1").andExpect(status().is4xxClientError());
		assertThat(statusOf(exitId)).isEqualTo("OFFERED");

		String accepted = accept(investor, exitId, TestApi.PASSWORD).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("ACCEPTED"))
			.andReturn().getResponse().getContentAsString();
		UUID withdrawal = UUID.fromString(JsonPath.read(accepted, "$.withdrawalId"));

		assertThat(jdbc.queryForObject("SELECT status FROM holdings WHERE id = ?", String.class, holding)).isEqualTo("EXITED");
		// Its capital is no longer counted as invested.
		mvc.perform(get("/api/v1/portfolio").header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(jsonPath("$.activeHoldings").value(0))
			.andExpect(jsonPath("$.totalsByCurrency[0].amount").value("0.00"));
		mvc.perform(get("/api/v1/withdrawals/overview").header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(jsonPath("$.totalInvestment.amount").value("0.00"));
		assertThat(jdbc.queryForObject("SELECT completed_at IS NOT NULL FROM rent_accruals WHERE holding_id = ?",
				Boolean.class, holding)).isTrue();
		Map<String, Object> w = jdbc.queryForMap("""
				SELECT status, origin, amount, fee_amount, tax_amount, net_amount, early_exit_id, user_id
				FROM withdrawals WHERE id = ?""", withdrawal);
		assertThat(w.get("status")).isEqualTo("SUBMITTED");
		assertThat(w.get("origin")).isEqualTo("REQUESTED");
		assertThat((BigDecimal) w.get("amount")).isEqualByComparingTo("45000");
		assertThat((BigDecimal) w.get("fee_amount")).isZero();
		assertThat((BigDecimal) w.get("tax_amount")).isZero();
		assertThat((BigDecimal) w.get("net_amount")).isEqualByComparingTo("45000");
		assertThat(w.get("early_exit_id")).isEqualTo(exitId);
		// The investment has ended: the settlement cannot be cancelled back into the wallet.
		mvc.perform(get("/api/v1/withdrawals/{id}", withdrawal).header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.earlyExitId").value(exitId.toString()));
		mvc.perform(post("/api/v1/withdrawals/{id}/cancel", withdrawal).header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(status().isConflict());
		assertThat(jdbc.queryForObject("SELECT status FROM withdrawals WHERE id = ?", String.class, withdrawal)).isEqualTo("SUBMITTED");
		assertThat(jdbc.queryForObject("SELECT status FROM support_tickets WHERE id = ?", String.class, ticket))
			.isEqualTo("RESOLVED");
		assertThat(api.auditCount("EARLY_EXIT_ACCEPTED", exitId)).isEqualTo(1);

		// Nothing more is ever credited for it, and the ledger balances.
		payouts.creditDue();
		assertThat(rentCredits(holding)).isZero();
		assertThat(earnedBy(upline)).isZero();
		assertThat(jdbc.queryForList("""
				SELECT sum(CASE direction WHEN 'DEBIT' THEN amount ELSE -amount END) = 0
				FROM ledger_entries e JOIN ledger_transactions t ON t.id = e.transaction_id GROUP BY t.currency
				""", Boolean.class)).containsOnly(true);
		request(investor, holding).andExpect(status().isUnprocessableContent());
	}

	@Test
	void aDeclinedExitCreditsTheReturnsHeldBackWithTheUplinesCommission() throws Exception {
		Account upline = network(investors.approvedInvestor());
		Account investor = investors.approve(api.register(referrals.codeOf(upline.id())));
		UUID holding = runningForAMonth(investor);
		UUID exitId = UUID.fromString(JsonPath.read(request(investor, holding).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.id"));

		payouts.creditDue();
		assertThat(rentCredits(holding)).isZero();

		// Before any offer, the investor withdraws the request: the investment carries on.
		accept(investor, exitId, TestApi.PASSWORD).andExpect(status().isConflict());
		mvc.perform(post("/api/v1/early-exits/{id}/decline", exitId).header(HttpHeaders.AUTHORIZATION, investor.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Changed my mind\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DECLINED"));

		payouts.creditDue();
		assertThat(rentCredits(holding)).isPositive();
		assertThat(earnedBy(upline)).isPositive();
		assertThat(jdbc.queryForObject("SELECT status FROM holdings WHERE id = ?", String.class, holding)).isEqualTo("ACTIVE");
	}

	@Test
	void supportTurnsARequestDownAndTheInvestorMayAskAgain() throws Exception {
		Account investor = investors.approvedInvestor();
		UUID holding = runningForAMonth(investor);
		UUID exitId = UUID.fromString(JsonPath.read(request(investor, holding).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.id"));

		// Finance cannot act on a ticket still with support.
		staff(api.staff("FINANCE"), "/api/v1/admin/early-exits/{id}/reject", exitId, "{\"reason\":\"No\"}")
			.andExpect(status().isNotFound());
		staff(api.staff("SUPPORT"), "/api/v1/admin/early-exits/{id}/reject", exitId,
				"{\"reason\":\"The plan's lock-in has not passed\"}")
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
		assertThat(api.auditCount("EARLY_EXIT_REJECTED", exitId)).isEqualTo(1);

		payouts.creditDue();
		assertThat(rentCredits(holding)).isPositive();
		request(investor, holding).andExpect(status().isCreated());
	}

	@Test
	void onlyARunningInvestmentOfYourOwnCanBeExited() throws Exception {
		Account investor = investors.approvedInvestor();
		String orderId = investors.paidOrder(investor, offerings.plan(), 1);
		UUID awaiting = jdbc.queryForObject("SELECT id FROM holdings WHERE order_id = ?::uuid", UUID.class, orderId);
		request(investor, awaiting).andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.message").value(containsString("has not started yet")));
		request(api.register(), awaiting).andExpect(status().isNotFound());
	}

	// ----------------------------------------------------------------------------- helpers

	/** An active investment whose lease started a month ago, with nothing credited yet. */
	private UUID runningForAMonth(Account investor) throws Exception {
		String orderId = investors.invest(investor, offerings.plan(), 1);
		UUID holding = jdbc.queryForObject("SELECT id FROM holdings WHERE order_id = ?::uuid", UUID.class, orderId);
		jdbc.update("""
				UPDATE rent_accruals
				SET starts_at = start, ends_at = (start AT TIME ZONE 'UTC' + make_interval(months => tenure_months)) AT TIME ZONE 'UTC',
				    credited_until = start
				FROM (SELECT (date_trunc('hour', now() AT TIME ZONE 'UTC') - interval '1 month') AT TIME ZONE 'UTC' AS start) t
				WHERE holding_id = ?""", holding);
		jdbc.update("DELETE FROM rent_credits WHERE holding_id = ?", holding);
		return holding;
	}

	private ResultActions request(Account investor, UUID holding) throws Exception {
		return mvc.perform(post("/api/v1/holdings/{id}/early-exit", holding).header(HttpHeaders.AUTHORIZATION, investor.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"I need the money for my daughter's wedding\"}"));
	}

	private ResultActions offer(Account finance, UUID exitId, String amount) throws Exception {
		return staff(finance, "/api/v1/admin/early-exits/{id}/offer", exitId,
				"{\"amount\":" + amount + ",\"note\":\"Principal less the returns already paid\"}");
	}

	private ResultActions accept(Account investor, UUID exitId, String password) throws Exception {
		return mvc.perform(post("/api/v1/early-exits/{id}/accept", exitId).header(HttpHeaders.AUTHORIZATION, investor.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + password + "\"}"));
	}

	private ResultActions staff(Account who, String path, UUID id, String json) throws Exception {
		return mvc.perform(post(path, id).header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private String statusOf(UUID exitId) {
		return jdbc.queryForObject("SELECT status FROM early_exits WHERE id = ?", String.class, exitId);
	}

	private int rentCredits(UUID holding) {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM rent_credits WHERE holding_id = ?", Integer.class, holding);
		return count == null ? 0 : count;
	}

	private BigDecimal earnedBy(Account account) {
		return jdbc.queryForObject("SELECT coalesce(sum(amount), 0) FROM referral_earnings WHERE beneficiary_user_id = ?",
				BigDecimal.class, account.id());
	}

	private Account network(Account account) {
		jdbc.update("INSERT INTO network_investors (user_id, signups_join_network, created_at) VALUES (?, false, now())",
				account.id());
		return account;
	}

}
