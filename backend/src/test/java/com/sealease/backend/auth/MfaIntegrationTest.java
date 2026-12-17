package com.sealease.backend.auth;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.auth.mfa.TestAuthenticator;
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
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Multi-factor sign-in: required of staff, set up at first sign-in, recovery codes, and administrators' resets. */
@IntegrationTest
class MfaIntegrationTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private TestApi api;

	@BeforeEach
	void setUp() {
		api = new TestApi(mvc, jdbc);
	}

	@Test
	void investorsSignInWithThePasswordAloneUnlessTheyTurnItOn() throws Exception {
		Account investor = api.register();
		MvcResult result = api.passwordStep(investor.email(), TestApi.PASSWORD);
		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(), "$.accessToken")).isNotBlank();
	}

	@Test
	void aStaffMemberSetsUpAnAuthenticatorAtFirstSignInAndNeedsACodeAfterwards() throws Exception {
		Account employee = staffWithoutMfa();

		// First sign-in: no session until a code from the new authenticator confirms it.
		String body = api.passwordStep(employee.email(), TestApi.PASSWORD).getResponse().getContentAsString();
		assertThat(JsonPath.<Boolean>read(body, "$.mfaRequired")).isTrue();
		assertThat(JsonPath.<Boolean>read(body, "$.enrollmentRequired")).isTrue();
		assertThat(body).doesNotContain("accessToken");
		String secret = JsonPath.read(body, "$.secret");
		assertThat(JsonPath.<String>read(body, "$.otpauthUri")).startsWith("otpauth://totp/SeaLease:")
			.contains("secret=" + secret);
		assertThat(mfaEnabled(employee.id())).isFalse();

		String token = JsonPath.read(body, "$.mfaToken");
		assertThat(api.mfaStep(token, "000000").getResponse().getStatus()).isEqualTo(401);
		MvcResult enrolled = api.mfaStep(token, TestAuthenticator.nextCode(employee.id(), secret));
		assertThat(enrolled.getResponse().getStatus()).isEqualTo(200);
		List<String> recovery = JsonPath.read(enrolled.getResponse().getContentAsString(), "$.recoveryCodes");
		assertThat(recovery).hasSize(10).allMatch(code -> code.matches("[a-z2-9]{4}-[a-z2-9]{4}"));
		TestAuthenticator.remember(employee.id(), secret);
		assertThat(mfaEnabled(employee.id())).isTrue();
		assertThat(api.auditCount("MFA_ENROLLED", employee.id())).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from user_mfa where user_id = ? and secret_encrypted like ?",
				Integer.class, employee.id(), "%" + secret + "%")).isZero();

		// Later sign-ins ask for a code, with no new secret, and the challenge is single-use.
		String next = api.passwordStep(employee.email(), TestApi.PASSWORD).getResponse().getContentAsString();
		assertThat(JsonPath.<Boolean>read(next, "$.enrollmentRequired")).isFalse();
		assertThat(JsonPath.<Object>read(next, "$.secret")).isNull();
		String nextToken = JsonPath.read(next, "$.mfaToken");
		MvcResult signedIn = api.mfaStep(nextToken, TestAuthenticator.nextCode(employee.id()));
		assertThat(signedIn.getResponse().getStatus()).isEqualTo(200);
		assertThat(JsonPath.<Object>read(signedIn.getResponse().getContentAsString(), "$.recoveryCodes")).isNull();
		assertThat(api.mfaStep(nextToken, TestAuthenticator.nextCode(employee.id())).getResponse().getStatus())
			.isEqualTo(401);

		mvc.perform(get("/api/v1/auth/mfa").header(HttpHeaders.AUTHORIZATION,
				"Bearer " + JsonPath.read(signedIn.getResponse().getContentAsString(), "$.accessToken")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled").value(true))
			.andExpect(jsonPath("$.required").value(true))
			.andExpect(jsonPath("$.recoveryCodesLeft").value(10));
	}

	@Test
	void aCodeIsAcceptedOnlyOnce() throws Exception {
		Account employee = enrolledStaff();
		String code = TestAuthenticator.nextCode(employee.id());
		assertThat(api.mfaStep(challenge(employee), code).getResponse().getStatus()).isEqualTo(200);
		assertThat(api.mfaStep(challenge(employee), code).getResponse().getStatus()).isEqualTo(401);
	}

	@Test
	void aRecoveryCodeSignsInOnceInsteadOfTheAuthenticator() throws Exception {
		Account employee = staffWithoutMfa();
		String body = api.passwordStep(employee.email(), TestApi.PASSWORD).getResponse().getContentAsString();
		String secret = JsonPath.read(body, "$.secret");
		MvcResult enrolled = api.mfaStep(JsonPath.read(body, "$.mfaToken"),
				TestAuthenticator.nextCode(employee.id(), secret));
		TestAuthenticator.remember(employee.id(), secret);
		String recovery = JsonPath.<List<String>>read(enrolled.getResponse().getContentAsString(), "$.recoveryCodes")
			.getFirst();

		// Typed in capitals and without the dash, it still works.
		assertThat(api.mfaStep(challenge(employee), recovery.replace("-", "").toUpperCase()).getResponse().getStatus())
			.isEqualTo(200);
		assertThat(api.auditCount("MFA_RECOVERY_CODE_USED", employee.id())).isEqualTo(1);
		assertThat(api.mfaStep(challenge(employee), recovery).getResponse().getStatus()).isEqualTo(401);
	}

	@Test
	void fiveWrongCodesEndTheSignIn() throws Exception {
		Account employee = enrolledStaff();
		String token = challenge(employee);
		for (int i = 0; i < 4; i++) {
			api.mfaStep(token, "000000").getResponse();
		}
		mvc.perform(post("/api/v1/auth/mfa/verify").contentType(MediaType.APPLICATION_JSON)
				.content("{\"mfaToken\":\"" + token + "\",\"code\":\"000000\"}"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("MFA_CHALLENGE_EXPIRED"));
		assertThat(api.mfaStep(token, TestAuthenticator.nextCode(employee.id())).getResponse().getStatus())
			.isEqualTo(401);
		assertThat(api.auditCount("MFA_VERIFICATION_FAILED", employee.id())).isEqualTo(5);
	}

	@Test
	void anAdministratorResetsAnAuthenticatorAndTheEmployeeSetsUpANewOne() throws Exception {
		Account employee = enrolledStaff();
		Account admin = api.admin();

		mvc.perform(get("/api/v1/admin/users/{id}/mfa", employee.id()).header(HttpHeaders.AUTHORIZATION, admin.bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled").value(true));

		// A reason is required.
		mvc.perform(reset(employee.id(), admin, "")).andExpect(status().isBadRequest());
		mvc.perform(reset(employee.id(), admin, "Lost phone")).andExpect(status().isNoContent());

		assertThat(mfaEnabled(employee.id())).isFalse();
		assertThat(jdbc.queryForObject("select count(*) from mfa_recovery_codes where user_id = ?", Integer.class,
				employee.id())).isZero();
		assertThat(api.auditCount("MFA_RESET", employee.id())).isEqualTo(1);
		// Signed out everywhere.
		mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, employee.bearer()))
			.andExpect(status().isUnauthorized());
		// Nothing left to reset.
		mvc.perform(reset(employee.id(), admin, "Again")).andExpect(status().is(422));

		TestAuthenticator.forget(employee.id());
		String body = api.passwordStep(employee.email(), TestApi.PASSWORD).getResponse().getContentAsString();
		assertThat(JsonPath.<Boolean>read(body, "$.enrollmentRequired")).isTrue();
	}

	@Test
	void resettingNeedsThePermissionAndCannotTargetOneself() throws Exception {
		Account employee = enrolledStaff();
		Account support = api.staff("SUPPORT");
		mvc.perform(reset(employee.id(), support, "Lost phone")).andExpect(status().isForbidden());

		Account admin = api.admin();
		mvc.perform(reset(admin.id(), admin, "Lost phone")).andExpect(status().isForbidden());
	}

	@Test
	void aSignInOpenWhenTheAccountIsSuspendedCannotBeFinished() throws Exception {
		Account employee = enrolledStaff();
		String token = challenge(employee);
		// Suspended while the code step is open.
		jdbc.update("update users set status = 'SUSPENDED' where id = ?", employee.id());

		MvcResult result = api.mfaStep(token, TestAuthenticator.nextCode(employee.id()));
		assertThat(result.getResponse().getStatus()).isEqualTo(401);
		assertThat(result.getResponse().getContentAsString()).doesNotContain("accessToken");
	}

	@Test
	void aSignInOpenWhenThePasswordChangesCannotBeFinished() throws Exception {
		Account employee = enrolledStaff();
		String token = challenge(employee);
		jdbc.update("""
				update users set password_changed_at = (select max(created_at) from mfa_challenges where user_id = ?)
					+ interval '1 second' where id = ?""", employee.id(), employee.id());

		MvcResult result = api.mfaStep(token, TestAuthenticator.nextCode(employee.id()));
		assertThat(result.getResponse().getStatus()).isEqualTo(401);
		assertThat(result.getResponse().getContentAsString()).doesNotContain("accessToken");
	}

	@Test
	void someoneNoLongerStaffKeepsTheirAuthenticatorAndMayTurnItOff() throws Exception {
		Account former = enrolledStaff();
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.put("/api/v1/admin/users/{id}/roles", former.id())
				.header(HttpHeaders.AUTHORIZATION, api.admin().bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"roles\":[\"INVESTOR\"]}"))
			.andExpect(status().isOk());

		assertThat(api.passwordStep(former.email(), TestApi.PASSWORD).getResponse().getStatus()).isEqualTo(202);
		Account investor = api.login(former.email(), TestApi.PASSWORD);
		mvc.perform(post("/api/v1/auth/mfa/disable").header(HttpHeaders.AUTHORIZATION, investor.bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + TestApi.PASSWORD + "\",\"code\":\"" + TestAuthenticator.nextCode(former.id())
						+ "\"}"))
			.andExpect(status().isNoContent());
		assertThat(api.passwordStep(former.email(), TestApi.PASSWORD).getResponse().getStatus()).isEqualTo(200);
	}

	private org.springframework.test.web.servlet.RequestBuilder reset(UUID userId, Account actor, String reason) {
		return post("/api/v1/admin/users/{id}/mfa/reset", userId).header(HttpHeaders.AUTHORIZATION, actor.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"reason\":\"" + reason + "\"}");
	}

	/** A staff account that has not signed in since getting its role, so it has no authenticator yet. */
	private Account staffWithoutMfa() throws Exception {
		Account investor = api.register();
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.put("/api/v1/admin/users/{id}/roles", investor.id())
				.header(HttpHeaders.AUTHORIZATION, api.admin().bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"roles\":[\"SUPPORT\"]}"))
			.andExpect(status().isOk());
		return investor;
	}

	/** A staff account with an authenticator, signed in. */
	private Account enrolledStaff() throws Exception {
		return api.staff("SUPPORT");
	}

	private String challenge(Account account) throws Exception {
		MvcResult result = api.passwordStep(account.email(), TestApi.PASSWORD);
		assertThat(result.getResponse().getStatus()).isEqualTo(202);
		return JsonPath.read(result.getResponse().getContentAsString(), "$.mfaToken");
	}

	private boolean mfaEnabled(UUID userId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("select mfa_enabled from users where id = ?", Boolean.class,
				userId));
	}

}
