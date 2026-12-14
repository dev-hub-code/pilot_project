package com.sealease.backend.privacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.support.IntegrationTest;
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

/** The privacy notice: nothing is asked until it is published; then everyone agrees to the exact version shown. */
@IntegrationTest
class PrivacyIntegrationTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private TestApi api;
	private Account admin;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		admin = api.admin();
	}

	/** The database is shared: with a notice left in force, every other test's sign-up would be refused. */
	@AfterEach
	void unpublish() {
		jdbc.update("DELETE FROM privacy_consents");
		jdbc.update("DELETE FROM privacy_notice_versions");
	}

	@Test
	void nothingIsAskedUntilANoticeIsPublished() throws Exception {
		mvc.perform(get("/api/v1/public/privacy-notice")).andExpect(status().isOk())
			.andExpect(jsonPath("$.notice").value(nullValue()));
		String email = email();
		register(email, null).andExpect(status().is2xxSuccessful());
		assertThat(consents(email)).isZero();
		enquire(email(), null).andExpect(status().isAccepted());
	}

	@Test
	void signingUpRecordsAgreementToTheVersionShown() throws Exception {
		int version = publish("First wording");
		mvc.perform(get("/api/v1/public/privacy-notice")).andExpect(jsonPath("$.notice.version").value(version))
			.andExpect(jsonPath("$.notice.body").value("First wording"));

		String email = email();
		register(email, null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString("agree to the privacy notice")));
		int newer = publish("Second wording");
		register(email, version).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString("has changed")));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email)).isZero();

		register(email, newer).andExpect(status().is2xxSuccessful());
		assertThat(jdbc.queryForObject("""
				SELECT c.notice_version || ' ' || c.source FROM privacy_consents c JOIN users u ON u.id = c.user_id
				WHERE u.email = ?""", String.class, email)).isEqualTo(newer + " SIGN_UP");
	}

	@Test
	void existingInvestorsAreAskedOnceForEachVersion() throws Exception {
		Account investor = api.register();
		consentStatus(investor).andExpect(jsonPath("$.agreed").value(true)).andExpect(jsonPath("$.version").value(nullValue()));

		int version = publish("First wording");
		consentStatus(investor).andExpect(jsonPath("$.agreed").value(false)).andExpect(jsonPath("$.version").value(version));
		agree(investor, version).andExpect(status().isOk()).andExpect(jsonPath("$.agreed").value(true));
		agree(investor, version).andExpect(status().isOk());
		assertThat(api.auditCount("PRIVACY_CONSENT_GIVEN", investor.id())).isEqualTo(1);

		int newer = publish("Second wording");
		consentStatus(investor).andExpect(jsonPath("$.agreed").value(false));
		agree(investor, version).andExpect(status().isBadRequest());
		agree(investor, newer).andExpect(jsonPath("$.agreed").value(true));
		// The earlier agreement stays on record.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM privacy_consents WHERE user_id = ?", Integer.class, investor.id()))
			.isEqualTo(2);
	}

	@Test
	void enquiriesRecordTheVersionAgreedTo() throws Exception {
		int version = publish("Wording");
		String email = email();
		enquire(email, null).andExpect(status().isBadRequest());
		enquire(email, version).andExpect(status().isAccepted());
		assertThat(jdbc.queryForObject("SELECT privacy_notice_version FROM leads WHERE email = ?", Integer.class, email))
			.isEqualTo(version);
	}

	@Test
	void onlyTermsManagersPublishAndNeverWithBlanksLeft() throws Exception {
		save(api.register(), "Wording").andExpect(status().isForbidden());
		save(admin, "Write to [TO CONFIRM: privacy email].").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString("TO CONFIRM")));
		mvc.perform(get("/api/v1/public/privacy-notice")).andExpect(jsonPath("$.notice").value(nullValue()));
	}

	@Test
	void privacyRequestsAreASupportCategory() {
		assertThat(jdbc.queryForObject("SELECT count(*) FROM support_categories WHERE category = 'PRIVACY'", Integer.class))
			.isEqualTo(5);
	}

	private int publish(String body) throws Exception {
		return JsonPath.read(save(admin, body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.version");
	}

	private ResultActions save(Account actor, String body) throws Exception {
		return mvc.perform(put("/api/v1/admin/privacy-notice").header(HttpHeaders.AUTHORIZATION, actor.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Privacy Notice\",\"body\":\"" + body + "\"}"));
	}

	private ResultActions register(String email, Integer version) throws Exception {
		return mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
				{"acceptTerms":true,"email":"%s","password":"%s","firstName":"Priya","lastName":"Nair","phone":"%s",
				 "privacyNoticeVersion":%s}""".formatted(email, TestApi.PASSWORD, TestApi.mobile(), version)));
	}

	private ResultActions enquire(String email, Integer version) throws Exception {
		return mvc.perform(post("/api/v1/public/leads").contentType(MediaType.APPLICATION_JSON).content("""
				{"firstName":"Priya","email":"%s","phone":"%s","phoneCountry":"IN","country":"IN","interest":"UNSURE",
				 "consent":true,"privacyNoticeVersion":%s}""".formatted(email, TestApi.mobile(), version)));
	}

	private ResultActions consentStatus(Account who) throws Exception {
		return mvc.perform(get("/api/v1/users/me/privacy-consent").header(HttpHeaders.AUTHORIZATION, who.bearer()));
	}

	private ResultActions agree(Account who, int version) throws Exception {
		return mvc.perform(post("/api/v1/users/me/privacy-consent").header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + version + "}"));
	}

	private int consents(String email) {
		return jdbc.queryForObject("SELECT count(*) FROM privacy_consents c JOIN users u ON u.id = c.user_id WHERE u.email = ?",
				Integer.class, email);
	}

	private static String email() {
		return "privacy-" + UUID.randomUUID() + "@example.com";
	}

}
