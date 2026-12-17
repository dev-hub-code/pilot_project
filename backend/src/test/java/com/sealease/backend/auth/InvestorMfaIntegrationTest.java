package com.sealease.backend.auth;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.auth.mfa.TestAuthenticator;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.SentMail;
import com.sealease.backend.support.TestApi;
import com.sealease.backend.support.TestApi.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Two-step sign-in is an investor's choice: turned on and off in settings, and reset by email when the phone is lost. */
@IntegrationTest
class InvestorMfaIntegrationTest {

	private static final Pattern CODE = Pattern.compile("^\\s+(\\d{6})$", Pattern.MULTILINE);

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@MockitoBean
	private JavaMailSender mail;

	private TestApi api;

	@BeforeEach
	void setUp() {
		api = new TestApi(mvc, jdbc);
	}

	@Test
	void anInvestorTurnsItOnAndThenNeedsACode() throws Exception {
		Account investor = api.register();
		call(investor, "enroll", "{\"password\":\"Wrong-Pass-1\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("The password is incorrect"));

		String body = enroll(investor);
		String secret = JsonPath.read(body, "$.secret");
		String token = JsonPath.read(body, "$.mfaToken");
		// Not on until a code confirms it, and the setup token opens no session at the sign-in step.
		assertThat(api.passwordStep(investor.email(), TestApi.PASSWORD).getResponse().getStatus()).isEqualTo(200);
		investor = api.login(investor.email(), TestApi.PASSWORD);
		assertThat(api.mfaStep(token, TestAuthenticator.nextCode(investor.id(), secret)).getResponse().getStatus())
			.isEqualTo(401);
		TestAuthenticator.forget(investor.id());
		confirm(investor, token, "000000").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_CODE"));
		// Nobody else may confirm it.
		confirm(api.register(), token, TestAuthenticator.codeAt(secret, java.time.Instant.now()))
			.andExpect(status().isUnprocessableContent());

		String confirmed = confirm(investor, token, TestAuthenticator.nextCode(investor.id(), secret))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<String>>read(confirmed, "$.recoveryCodes")).hasSize(10);
		TestAuthenticator.remember(investor.id(), secret);
		assertThat(api.auditCount("MFA_ENROLLED", investor.id())).isEqualTo(1);
		call(investor, "enroll", "{\"password\":\"" + TestApi.PASSWORD + "\"}").andExpect(status().isUnprocessableContent());

		String step = api.passwordStep(investor.email(), TestApi.PASSWORD).getResponse().getContentAsString();
		assertThat(JsonPath.<Boolean>read(step, "$.mfaRequired")).isTrue();
		assertThat(JsonPath.<Boolean>read(step, "$.enrollmentRequired")).isFalse();
		assertThat(JsonPath.<Boolean>read(step, "$.emailReset")).isTrue();
		assertThat(step).doesNotContain("accessToken");
		Account signedIn = api.login(investor.email(), TestApi.PASSWORD);
		mvc.perform(get("/api/v1/auth/mfa").header(HttpHeaders.AUTHORIZATION, signedIn.bearer()))
			.andExpect(jsonPath("$.enabled").value(true))
			.andExpect(jsonPath("$.required").value(false));
	}

	@Test
	void turningItOffTakesThePasswordAndACode() throws Exception {
		Account investor = withMfa();
		disable(investor, "Wrong-Pass-1", TestAuthenticator.nextCode(investor.id())).andExpect(status().isBadRequest());
		disable(investor, TestApi.PASSWORD, "000000").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_CODE"));
		assertThat(api.passwordStep(investor.email(), TestApi.PASSWORD).getResponse().getStatus()).isEqualTo(202);

		disable(investor, TestApi.PASSWORD, TestAuthenticator.nextCode(investor.id())).andExpect(status().isNoContent());
		assertThat(api.auditCount("MFA_DISABLED", investor.id())).isEqualTo(1);
		assertThat(api.passwordStep(investor.email(), TestApi.PASSWORD).getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	void aSignedInInvestorWithoutTheirPhoneTurnsItOffWithAnEmailedCode() throws Exception {
		Account investor = withMfa();
		call(investor, "email-code", "").andExpect(status().isAccepted());
		disable(investor, TestApi.PASSWORD, emailedCode(investor)).andExpect(status().isNoContent());
		call(investor, "email-code", "").andExpect(status().isUnprocessableContent());
		assertThat(api.passwordStep(investor.email(), TestApi.PASSWORD).getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	void anInvestorWhoLostTheirPhoneSignsInWithAnEmailedCodeAndItIsOffAfterwards() throws Exception {
		Account investor = withMfa();
		String token = challenge(investor);
		requestReset(token).andExpect(status().isAccepted());
		String code = emailedCode(investor);
		String wrong = code.equals("000000") ? "111111" : "000000";

		// The emailed code is not an authenticator code.
		assertThat(api.mfaStep(token, code).getResponse().getStatus()).isEqualTo(401);
		confirmReset(token, wrong).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_RESET_CODE"));
		String body = confirmReset(token, code).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		mvc.perform(get("/api/v1/auth/mfa").header(HttpHeaders.AUTHORIZATION, "Bearer " + JsonPath.read(body, "$.accessToken")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled").value(false));
		assertThat(jdbc.queryForObject("select count(*) from mfa_recovery_codes where user_id = ?", Integer.class,
				investor.id())).isZero();
		assertThat(api.auditCount("MFA_DISABLED", investor.id())).isEqualTo(1);
		// Works once.
		confirmReset(token, code).andExpect(status().isUnauthorized());
		assertThat(api.passwordStep(investor.email(), TestApi.PASSWORD).getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	void fiveWrongGuessesEndTheEmailedCode() throws Exception {
		Account investor = withMfa();
		String token = challenge(investor);
		requestReset(token).andExpect(status().isAccepted());
		String code = emailedCode(investor);
		String wrong = code.equals("000000") ? "111111" : "000000";
		for (int i = 0; i < 4; i++) {
			confirmReset(token, wrong).andExpect(status().isBadRequest());
		}
		confirmReset(token, wrong).andExpect(jsonPath("$.message").value("Too many wrong codes; request a new one"));
		confirmReset(token, code).andExpect(status().isBadRequest());
		assertThat(api.passwordStep(investor.email(), TestApi.PASSWORD).getResponse().getStatus()).isEqualTo(202);
	}

	@Test
	void anEmailedCodeNeedsThePasswordStepFirst() throws Exception {
		requestReset("not-a-sign-in").andExpect(status().isUnauthorized());
	}

	@Test
	void staffCannotTurnItOffOrResetItByEmail() throws Exception {
		Account employee = api.staff("SUPPORT");
		call(employee, "email-code", "").andExpect(status().isForbidden());
		disable(employee, TestApi.PASSWORD, TestAuthenticator.nextCode(employee.id())).andExpect(status().isForbidden());
		call(employee, "enroll", "{\"password\":\"" + TestApi.PASSWORD + "\"}").andExpect(status().isForbidden());
		String body = api.passwordStep(employee.email(), TestApi.PASSWORD).getResponse().getContentAsString();
		assertThat(JsonPath.<Boolean>read(body, "$.emailReset")).isFalse();
		String token = JsonPath.read(body, "$.mfaToken");
		requestReset(token).andExpect(status().isForbidden());
		confirmReset(token, "123456").andExpect(status().isForbidden());
	}

	@Test
	void theEmailAddressMustBeConfirmedFirst() throws Exception {
		Account investor = api.register();
		jdbc.update("update users set email_verified_at = null where id = ?", investor.id());
		call(investor, "enroll", "{\"password\":\"" + TestApi.PASSWORD + "\"}").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
	}

	private Account withMfa() throws Exception {
		Account investor = api.register();
		String body = enroll(investor);
		String secret = JsonPath.read(body, "$.secret");
		confirm(investor, JsonPath.read(body, "$.mfaToken"), TestAuthenticator.nextCode(investor.id(), secret))
			.andExpect(status().isOk());
		TestAuthenticator.remember(investor.id(), secret);
		return investor;
	}

	private String enroll(Account account) throws Exception {
		return call(account, "enroll", "{\"password\":\"" + TestApi.PASSWORD + "\"}").andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
	}

	private ResultActions confirm(Account account, String token, String code) throws Exception {
		return call(account, "enroll/confirm", "{\"mfaToken\":\"" + token + "\",\"code\":\"" + code + "\"}");
	}

	private ResultActions disable(Account account, String password, String code) throws Exception {
		return call(account, "disable", "{\"password\":\"" + password + "\",\"code\":\"" + code + "\"}");
	}

	private ResultActions call(Account account, String path, String json) throws Exception {
		return mvc.perform(post("/api/v1/auth/mfa/" + path).header(HttpHeaders.AUTHORIZATION, account.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions requestReset(String token) throws Exception {
		return mvc.perform(post("/api/v1/auth/mfa/reset/request").contentType(MediaType.APPLICATION_JSON)
			.content("{\"mfaToken\":\"" + token + "\"}"));
	}

	private ResultActions confirmReset(String token, String code) throws Exception {
		return mvc.perform(post("/api/v1/auth/mfa/reset/confirm").contentType(MediaType.APPLICATION_JSON)
			.content("{\"mfaToken\":\"" + token + "\",\"code\":\"" + code + "\"}"));
	}

	private String challenge(Account account) throws Exception {
		return JsonPath.read(api.passwordStep(account.email(), TestApi.PASSWORD).getResponse().getContentAsString(),
				"$.mfaToken");
	}

	private String emailedCode(Account account) {
		SentMail last = SentMail.lastTo(mail, account.email());
		assertThat(last.subject()).endsWith(" is your SeaLease two-step sign-in reset code");
		Matcher code = CODE.matcher(last.text());
		assertThat(code.find()).as("code in: %s", last.text()).isTrue();
		return code.group(1);
	}

}
