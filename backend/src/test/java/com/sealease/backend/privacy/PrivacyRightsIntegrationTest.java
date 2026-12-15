package com.sealease.backend.privacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.OfferingFixtures;
import com.sealease.backend.support.TestApi;
import com.sealease.backend.support.TestApi.Account;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** People's rights over their data: a copy, corrections, deletion requests, a nominee, and withdrawing consent. */
@IntegrationTest
class PrivacyRightsIntegrationTest {

	private static final String MINE = "/api/v1/users/me/privacy";
	private static final String ADMIN = "/api/v1/admin/privacy-requests";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private TestApi api;
	private Account investor;
	private Account officer;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		investor = api.register();
		officer = api.staff("COMPLIANCE_MANAGER");
	}

	/** The database is shared: with a notice left in force, every other test's sign-up would be refused. */
	@AfterEach
	void unpublish() {
		jdbc.update("DELETE FROM privacy_consents");
		jdbc.update("DELETE FROM privacy_notice_versions");
	}

	@Test
	void theExportHoldsThePersonsOwnDataOnlyAndIsAudited() throws Exception {
		Account other = api.register();
		call(investor, get(MINE + "/export")).andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
			.andExpect(jsonPath("$.account[0].email").value(investor.email()))
			.andExpect(jsonPath("$.signInSessions[0].created_at").isString())
			.andExpect(content().string(not(containsString(other.email()))))
			.andExpect(content().string(not(containsString("password"))))
			.andExpect(content().string(not(containsString("encrypted"))));
		assertThat(api.auditCount("PERSONAL_DATA_EXPORTED", investor.id())).isEqualTo(1);
		mvc.perform(get(MINE + "/export")).andExpect(status().isUnauthorized());
	}

	@Test
	void theExportLeavesOutInternalStaffNotes() throws Exception {
		UUID ticket = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO support_tickets (id, reference, user_id, subject, category, status, priority, first_response_due_at,
				    last_message_at, version, created_at, updated_at)
				VALUES (?, ?, ?, 'Help', 'PRIVACY', 'OPEN', 'NORMAL', now(), now(), 0, now(), now())""",
				ticket, "TST-" + ticket.toString().substring(0, 8), investor.id());
		message(ticket, investor.id(), false, "my own question");
		message(ticket, officer.id(), true, "secret staff note");
		call(investor, get(MINE + "/export")).andExpect(status().isOk())
			.andExpect(jsonPath("$.supportMessages[*].body").value(hasItem("my own question")))
			.andExpect(content().string(not(containsString("secret staff note"))));
	}

	@Test
	void aCompletedCorrectionChangesTheAccountAndForgetsTheValues() throws Exception {
		UUID id = request(investor, "{\"type\":\"CORRECTION\",\"correction\":{\"firstName\":\"Anaya\",\"dateOfBirth\":\"1990-06-15\"}}");
		Instant due = jdbc.queryForObject("SELECT due_at FROM privacy_requests WHERE id = ?", java.sql.Timestamp.class, id).toInstant();
		assertThat(due).isBetween(Instant.now().plus(Duration.ofDays(89)), Instant.now().plus(Duration.ofDays(91)));
		call(officer, get(ADMIN)).andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.request.id == '" + id + "')].request.correction.firstName").value(hasItem("Anaya")));

		answer(officer, id, "complete").andExpect(status().isNoContent());

		Map<String, Object> now = jdbc.queryForMap("""
				SELECT u.first_name, u.last_name, p.date_of_birth FROM users u JOIN user_profiles p ON p.user_id = u.id
				WHERE u.id = ?""", investor.id());
		assertThat(now.get("first_name")).isEqualTo("Anaya");
		assertThat(now.get("last_name")).as("what was not wrong stays").isNotNull().isNotEqualTo("Anaya");
		assertThat(now.get("date_of_birth")).hasToString("1990-06-15");
		overview(investor).andExpect(jsonPath("$.requests[0].status").value("COMPLETED"))
			.andExpect(jsonPath("$.requests[0].response").value("Our answer"))
			.andExpect(jsonPath("$.requests[0].correction").value(nullValue()));
		assertThat(api.auditCount("FIXED_DETAILS_CORRECTED", investor.id())).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM audit_logs WHERE entity_id = ? AND new_value::text LIKE '%Anaya%'""", Integer.class,
				investor.id().toString())).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND type = 'PRIVACY_REQUEST_ANSWERED'",
				Integer.class, investor.id())).isEqualTo(1);
		answer(officer, id, "complete").andExpect(status().isNotFound());
	}

	@Test
	void aCorrectionCannotMakeSomeoneUnderAge() throws Exception {
		UUID id = request(investor, "{\"type\":\"CORRECTION\",\"correction\":{\"dateOfBirth\":\"" + LocalDate.now().minusYears(17) + "\"}}");
		answer(officer, id, "complete").andExpect(status().isBadRequest());
		assertThat(jdbc.queryForObject("SELECT status FROM privacy_requests WHERE id = ?", String.class, id)).isEqualTo("OPEN");
	}

	@Test
	void requestsNeedTheirDetailsAndOnlyOneOfAKindIsOpen() throws Exception {
		send(investor, "{\"type\":\"CORRECTION\",\"correction\":{\"firstName\":\" \"}}").andExpect(status().isBadRequest());
		send(investor, "{\"type\":\"COMPLAINT\"}").andExpect(status().isBadRequest());
		send(investor, "{\"type\":\"CONSENT_WITHDRAWAL\"}").andExpect(status().isBadRequest());

		UUID id = request(investor, "{\"type\":\"DELETION\"}");
		send(investor, "{\"type\":\"DELETION\"}").andExpect(status().isConflict());
		call(api.register(), post(MINE + "/requests/" + id + "/cancel")).andExpect(status().isNotFound());
		call(investor, post(MINE + "/requests/" + id + "/cancel")).andExpect(status().isOk())
			.andExpect(jsonPath("$.requests[0].status").value("CANCELLED"));
		request(investor, "{\"type\":\"DELETION\"}");
	}

	@Test
	void aDeletionCanBeDeclinedWithTheReason() throws Exception {
		UUID id = request(investor, "{\"type\":\"DELETION\"}");
		call(officer, get(ADMIN)).andExpect(
				jsonPath("$[?(@.request.id == '" + id + "')].ties.runningInvestments").value(hasItem(0)));
		answer(officer, id, "decline").andExpect(status().isNoContent());
		overview(investor).andExpect(jsonPath("$.requests[0].status").value("DECLINED"));
	}

	@Test
	void withdrawingConsentStopsInvestingUntilTheyAgreeAgain() throws Exception {
		call(investor, post(MINE + "/withdraw-consent")).andExpect(status().isConflict());
		int version = publish();
		agree(version);

		call(investor, post(MINE + "/withdraw-consent")).andExpect(status().isOk())
			.andExpect(jsonPath("$.consent.agreed").value(false)).andExpect(jsonPath("$.consent.withdrawnAt").isString())
			.andExpect(jsonPath("$.requests[0].type").value("CONSENT_WITHDRAWAL"));
		String plan = "/api/v1/plans/" + new OfferingFixtures(mvc, api.admin()).plan();
		call(investor, get(plan)).andExpect(jsonPath("$.eligibility.reasons").value(hasItem(containsString("withdrew your consent"))));
		assertThat(api.auditCount("PRIVACY_CONSENT_WITHDRAWN", investor.id())).isEqualTo(1);
		UUID id = jdbc.queryForObject("SELECT id FROM privacy_requests WHERE user_id = ?", UUID.class, investor.id());
		answer(officer, id, "decline").andExpect(status().is4xxClientError());

		agree(version);
		call(investor, get(plan)).andExpect(
				jsonPath("$.eligibility.reasons").value(not(hasItem(containsString("withdrew your consent")))));
		overview(investor).andExpect(jsonPath("$.consent.agreed").value(true))
			.andExpect(jsonPath("$.consent.withdrawnAt").value(nullValue()))
			.andExpect(jsonPath("$.requests[0].status").value("CANCELLED"));
		// Both agreements are on the record.
		assertThat(api.auditCount("PRIVACY_CONSENT_GIVEN", investor.id())).isEqualTo(2);
	}

	@Test
	void aWithdrawalOutlastsANewerNotice() throws Exception {
		agree(publish());
		call(investor, post(MINE + "/withdraw-consent")).andExpect(status().isOk());
		int newer = publish();
		overview(investor).andExpect(jsonPath("$.consent.withdrawnAt").isString());
		agree(newer);
		overview(investor).andExpect(jsonPath("$.consent.withdrawnAt").value(nullValue()));
	}

	@Test
	void aNomineeIsKeptChangedAndRemovedAndStaffLooksAreAudited() throws Exception {
		nominate("{\"name\":\"Ravi\",\"relationship\":\"Brother\"}").andExpect(status().isBadRequest());
		nominate("{\"name\":\"Ravi\",\"relationship\":\"Brother\",\"phone\":\"+919876543210\"}").andExpect(status().isOk());
		nominate("{\"name\":\"Asha\",\"relationship\":\"Sister\",\"email\":\"asha@example.com\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.nominee.name").value("Asha")).andExpect(jsonPath("$.nominee.phone").value(nullValue()))
			.andExpect(jsonPath("$.nominee.reachable").doesNotExist());

		String path = "/api/v1/admin/users/" + investor.id() + "/nominee";
		call(investor, get(path)).andExpect(status().isForbidden());
		call(officer, get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Asha"));
		assertThat(api.auditCount("NOMINEE_VIEWED", investor.id())).isEqualTo(1);

		call(investor, delete(MINE + "/nominee")).andExpect(jsonPath("$.nominee").value(nullValue()));
		call(officer, get(path)).andExpect(status().isNoContent());
	}

	@Test
	void staffAccountsNomineesAreHiddenFromThoseWhoCannotSeeStaffAccounts() throws Exception {
		Account admin = api.admin();
		call(officer, get("/api/v1/admin/users/" + admin.id() + "/nominee")).andExpect(status().isNotFound());
		assertThat(api.auditCount("NOMINEE_VIEWED", admin.id())).isZero();
	}

	@Test
	void onlyPrivacyStaffAnswerAndNeverTheirOwnRequest() throws Exception {
		UUID id = request(investor, "{\"type\":\"COMPLAINT\",\"details\":\"You emailed the wrong person\"}");
		call(investor, get(ADMIN)).andExpect(status().isForbidden());
		Account support = api.staff("SUPPORT");
		call(support, get(ADMIN)).andExpect(status().isForbidden());
		answer(support, id, "complete").andExpect(status().isForbidden());

		UUID own = request(officer, "{\"type\":\"COMPLAINT\",\"details\":\"Mine\"}");
		answer(officer, own, "complete").andExpect(status().is4xxClientError());
		call(officer, post(ADMIN + "/" + id + "/complete").contentType(MediaType.APPLICATION_JSON).content("{\"response\":\" \"}"))
			.andExpect(status().isBadRequest());
		answer(officer, id, "complete").andExpect(status().isNoContent());
		call(officer, get(ADMIN).param("open", "false"))
			.andExpect(jsonPath("$[?(@.request.id == '" + id + "')].request.status").value(hasItem("COMPLETED")));
	}

	private void message(UUID ticket, UUID author, boolean internal, String body) {
		jdbc.update("""
				INSERT INTO ticket_messages (id, ticket_id, author_id, from_staff, internal, body, created_at)
				VALUES (?, ?, ?, ?, ?, ?, now())""", UUID.randomUUID(), ticket, author, internal, internal, body);
	}

	private ResultActions call(Account who, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private ResultActions overview(Account who) throws Exception {
		return call(who, get(MINE)).andExpect(status().isOk());
	}

	private ResultActions send(Account who, String json) throws Exception {
		return call(who, post(MINE + "/requests").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private UUID request(Account who, String json) throws Exception {
		return UUID.fromString(JsonPath.read(send(who, json).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString(), "$.requests[0].id"));
	}

	private ResultActions answer(Account who, UUID id, String how) throws Exception {
		return call(who, post(ADMIN + "/" + id + "/" + how).contentType(MediaType.APPLICATION_JSON)
			.content("{\"response\":\"Our answer\"}"));
	}

	private ResultActions nominate(String json) throws Exception {
		return call(investor, put(MINE + "/nominee").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private int publish() throws Exception {
		return JsonPath.read(call(api.admin(), put("/api/v1/admin/privacy-notice").contentType(MediaType.APPLICATION_JSON)
			.content("{\"title\":\"Privacy Notice\",\"body\":\"Wording " + UUID.randomUUID() + "\"}")).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString(), "$.version");
	}

	private void agree(int version) throws Exception {
		call(investor, post("/api/v1/users/me/privacy-consent").contentType(MediaType.APPLICATION_JSON)
			.content("{\"version\":" + version + "}")).andExpect(status().isOk());
	}

}
