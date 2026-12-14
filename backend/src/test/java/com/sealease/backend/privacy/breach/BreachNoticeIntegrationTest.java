package com.sealease.backend.privacy.breach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.SentMail;
import com.sealease.backend.support.TestApi;
import com.sealease.backend.support.TestApi.Account;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessagePreparator;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Breach notices: drafted, tried on oneself, then emailed to each person affected, once. */
@IntegrationTest
class BreachNoticeIntegrationTest {

	private static final String PATH = "/api/v1/admin/breach-notices";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private BreachNoticeService notices;
	@MockitoBean
	private JavaMailSender mail;

	private TestApi api;
	private Account officer;
	private Account one;
	private Account two;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		officer = api.staff("COMPLIANCE_MANAGER");
		one = api.register();
		two = api.register();
		org.mockito.Mockito.reset(mail);
	}

	@AfterEach
	void clear() {
		jdbc.update("DELETE FROM privacy_breach_recipients");
		jdbc.update("DELETE FROM privacy_breaches");
	}

	@Test
	void theChosenPeopleAreEachToldOnceInFull() throws Exception {
		String id = draft("CHOSEN", one.email().toUpperCase() + ",\\n" + two.email() + " " + two.email());
		call(get(PATH + "/" + id)).andExpect(jsonPath("$.recipients").value(2)).andExpect(jsonPath("$.boardDueAt").value("2026-03-04T10:00:00Z"));
		assertThat(notices.sendDue()).as("a draft is sent to no one").isZero();

		send(id, 2).andExpect(status().isOk());
		assertThat(notices.sendDue()).isEqualTo(2);
		assertThat(notices.sendDue()).isZero();

		List<SentMail> sent = SentMail.all(mail);
		assertThat(sent).flatExtracting(SentMail::to).containsExactlyInAnyOrder(one.email(), two.email());
		assertThat(sent.getFirst().subject()).isEqualTo("About your data");
		assertThat(sent.getFirst().text()).contains("What happened: A file was exposed.", "Second line.", "What it may mean for you: Calls from strangers.",
				"What we are doing: We closed it.", "What you can do: Change your password.", "Who to ask: privacy@example.com");
		call(get(PATH + "/" + id)).andExpect(jsonPath("$.sent").value(2)).andExpect(jsonPath("$.notice.chosenEmails").doesNotExist());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND type = 'DATA_BREACH'", Integer.class, one.id()))
			.isEqualTo(1);
		assertThat(api.auditCount("BREACH_NOTICE_SENT", UUID.fromString(id))).isEqualTo(1);
	}

	@Test
	void everyoneIncludesEnquiriesAndThoseWhoTurnedEmailsOffOrLeft() throws Exception {
		String enquirer = "lead-" + UUID.randomUUID() + "@example.com";
		jdbc.update("""
				INSERT INTO leads (id, reference, first_name, email, source, interest, stage, created_at, updated_at)
				VALUES (gen_random_uuid(), ?, 'Asha', ?, 'STAFF', 'UNSURE', 'NEW', now(), now())""", "T-" + enquirer.substring(5, 17), enquirer);
		jdbc.update("UPDATE user_profiles SET email_notifications = FALSE WHERE user_id = ?", one.id());
		jdbc.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", two.id());
		int accounts = recipients(draft("ACCOUNTS", ""));
		String everyone = draft("EVERYONE", "");
		int all = recipients(everyone);
		assertThat(all).isGreaterThan(accounts);
		assertThat(accounts).isEqualTo(jdbc.queryForObject("""
				SELECT count(*) FROM users u WHERE email NOT LIKE '%@deleted.invalid'
				  AND NOT EXISTS (SELECT 1 FROM demo_accounts d WHERE d.user_id = u.id)""", Integer.class));
		send(everyone, all).andExpect(status().isOk());
		assertThat(jdbc.queryForList("SELECT email FROM privacy_breach_recipients", String.class)).contains(one.email(), two.email(), enquirer);
	}

	@Test
	void itIsRefusedWhenTheNumberOfPeopleChangedAndOnceSentItIsFixed() throws Exception {
		String id = draft("CHOSEN", one.email());
		send(id, 5).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString("1 people, not 5")));
		send(id, 1).andExpect(status().isOk());
		send(id, 1).andExpect(status().isConflict());
		call(put(PATH + "/" + id).contentType(MediaType.APPLICATION_JSON).content(body("CHOSEN", two.email()))).andExpect(status().isConflict());
		call(delete(PATH + "/" + id)).andExpect(status().isConflict());
	}

	@Test
	void aFailedEmailIsTriedAgainThenGivenUpAndCanBeRetried() throws Exception {
		String id = draft("CHOSEN", one.email());
		send(id, 1).andExpect(status().isOk());
		doThrow(new MailSendException("down")).when(mail).send(any(MimeMessagePreparator.class));
		for (int i = 0; i < BreachNoticeService.MAX_ATTEMPTS; i++) {
			assertThat(notices.sendDue()).isZero();
			jdbc.update("UPDATE privacy_breach_recipients SET next_attempt_at = now() - interval '1 minute'");
		}
		call(get(PATH + "/" + id)).andExpect(jsonPath("$.failed").value(1)).andExpect(jsonPath("$.sent").value(0));

		doNothing().when(mail).send(any(MimeMessagePreparator.class));
		call(post(PATH + "/" + id + "/retry")).andExpect(status().isOk());
		assertThat(notices.sendDue()).isEqualTo(1);
		call(get(PATH + "/" + id)).andExpect(jsonPath("$.failed").value(0)).andExpect(jsonPath("$.sent").value(1));
	}

	@Test
	void aTestGoesOnlyToTheOneWhoAsks() throws Exception {
		String id = draft("CHOSEN", one.email());
		call(post(PATH + "/" + id + "/test")).andExpect(status().isNoContent());
		assertThat(SentMail.all(mail)).flatExtracting(SentMail::to).containsExactly(officer.email());
		doThrow(new MailSendException("down")).when(mail).send(any(MimeMessagePreparator.class));
		call(post(PATH + "/" + id + "/test")).andExpect(status().is4xxClientError());
	}

	@Test
	void strangersAreNotEmailedAndOnlyAuthorisedStaffSend() throws Exception {
		call(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body("CHOSEN", "stranger@example.org"))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(containsString("stranger@example.org")));
		call(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body("CHOSEN", ""))).andExpect(status().isBadRequest());
		for (Account other : List.of(one, api.staff("SUPPORT"), api.staff("PLATFORM_ADMIN"))) {
			mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, other.bearer())).andExpect(status().isForbidden());
		}
		verify(mail, never()).send(any(MimeMessagePreparator.class));
	}

	private int recipients(String id) throws Exception {
		return JsonPath.read(call(get(PATH + "/" + id)).andReturn().getResponse().getContentAsString(), "$.recipients");
	}

	private String draft(String audience, String emails) throws Exception {
		return JsonPath.read(call(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body(audience, emails)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
	}

	private static String body(String audience, String emails) {
		return """
				{"title":"About your data","discoveredAt":"2026-03-01T10:00:00Z","whatHappened":"A file was exposed.\\n\\nSecond line.",
				 "consequences":"Calls from strangers.","ourMeasures":"We closed it.","yourSteps":"Change your password.",
				 "contact":"privacy@example.com","audience":"%s","chosenEmails":"%s"}""".formatted(audience, emails);
	}

	private ResultActions send(String id, int recipients) throws Exception {
		return call(post(PATH + "/" + id + "/send").contentType(MediaType.APPLICATION_JSON).content("{\"recipients\":" + recipients + "}"));
	}

	private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, officer.bearer()));
	}

}
