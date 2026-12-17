package com.sealease.backend.privacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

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
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessagePreparator;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Staff record deletion requests that came by email, phone, letter or in person. */
@IntegrationTest
class RecordedDeletionRequestIntegrationTest {

	private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@MockitoBean
	private JavaMailSender mail;

	private TestApi api;
	private Account officer;
	private Account investor;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		officer = api.staff("COMPLIANCE_MANAGER");
		investor = api.register();
		reset(mail);
	}

	@Test
	void aSuspendedPersonsRequestIsRecordedToldToThemAndAnswered() throws Exception {
		jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", investor.id());
		LocalDate asked = LocalDate.now(INDIA).minusDays(10);
		record(officer, investor, "PHONE", asked).andExpect(status().isCreated()).andExpect(jsonPath("$.requestedAt").isNotEmpty());

		UUID id = jdbc.queryForObject("SELECT id FROM privacy_requests WHERE user_id = ?", UUID.class, investor.id());
		assertThat(jdbc.queryForObject("SELECT due_at FROM privacy_requests WHERE id = ?", java.sql.Timestamp.class, id).toInstant())
			.as("the 90 days run from the day they asked").isEqualTo(asked.atStartOfDay(INDIA).plusDays(90).toInstant());
		String mine = "$[?(@.request.id == '" + id + "')]";
		mvc.perform(get("/api/v1/admin/privacy-requests").header(HttpHeaders.AUTHORIZATION, officer.bearer()))
			.andExpect(jsonPath(mine + ".request.channel").value("PHONE"))
			.andExpect(jsonPath(mine + ".recorded.identityCheck").value("Called back on the registered number"));
		assertThat(jdbc.queryForObject("SELECT actor_user_id FROM audit_logs WHERE action = 'PRIVACY_REQUEST_CREATED' AND entity_id = ?",
				UUID.class, id.toString())).isEqualTo(officer.id());
		SentMail told = SentMail.lastTo(mail, investor.email());
		assertThat(told.text()).contains("Nothing has been deleted yet").contains("If you did not ask for this")
			.doesNotContain("registered number");

		mvc.perform(post("/api/v1/admin/privacy-requests/" + id + "/complete").header(HttpHeaders.AUTHORIZATION, officer.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"response\":\"Done.\"}")).andExpect(status().isNoContent());
		assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, investor.id())).isEqualTo("DISABLED");
		record(officer, investor, "EMAIL", asked).andExpect(status().isUnprocessableEntity())
			.andExpect(jsonPath("$.message").value(containsString("already closed")));
	}

	@Test
	void thePersonSeesItWithoutTheStaffNoteAndCanTakeItBack() throws Exception {
		record(officer, investor, "EMAIL", LocalDate.now(INDIA)).andExpect(status().isCreated());
		record(officer, investor, "EMAIL", LocalDate.now(INDIA)).andExpect(status().isConflict());
		String page = mvc.perform(get("/api/v1/users/me/privacy").header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(jsonPath("$.requests[0].channel").value("EMAIL")).andReturn().getResponse().getContentAsString();
		assertThat(page).doesNotContain("registered number");
		String id = com.jayway.jsonpath.JsonPath.read(page, "$.requests[0].id");
		mvc.perform(post("/api/v1/users/me/privacy/requests/" + id + "/cancel").header(HttpHeaders.AUTHORIZATION, investor.bearer()))
			.andExpect(status().isOk());
		record(officer, investor, "LETTER", LocalDate.now(INDIA)).andExpect(status().isCreated());
	}

	@Test
	void itIsRecordedEvenWhenTheEmailFails() throws Exception {
		doThrow(new MailSendException("down")).when(mail).send(any(MimeMessagePreparator.class));
		record(officer, investor, "LETTER", LocalDate.now(INDIA)).andExpect(status().isCreated());
	}

	@Test
	void wrongOnesAreRefused() throws Exception {
		record(officer, investor, "PHONE", LocalDate.now(INDIA).plusDays(1)).andExpect(status().isBadRequest());
		record(officer, investor, "PIGEON", LocalDate.now(INDIA)).andExpect(status().isBadRequest());
		send(officer, investor, "{\"channel\":\"PHONE\",\"receivedOn\":\"2026-01-01\",\"identityCheck\":\" \"}").andExpect(status().isBadRequest());
		record(officer, api.staff("SUPPORT"), "PHONE", LocalDate.now(INDIA)).andExpect(status().isUnprocessableEntity())
			.andExpect(jsonPath("$.message").value(containsString("employee")));
		record(officer, officer, "PHONE", LocalDate.now(INDIA)).andExpect(status().isUnprocessableEntity());
		record(api.staff("SUPPORT"), investor, "PHONE", LocalDate.now(INDIA)).andExpect(status().isForbidden());
		record(investor, investor, "PHONE", LocalDate.now(INDIA)).andExpect(status().isForbidden());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM privacy_requests WHERE user_id = ?", Integer.class, investor.id())).isZero();
	}

	private ResultActions record(Account actor, Account of, String channel, LocalDate receivedOn) throws Exception {
		return send(actor, of, "{\"channel\":\"" + channel + "\",\"receivedOn\":\"" + receivedOn
				+ "\",\"identityCheck\":\"Called back on the registered number\"}");
	}

	private ResultActions send(Account actor, Account of, String json) throws Exception {
		return mvc.perform(post("/api/v1/admin/users/" + of.id() + "/deletion-request").header(HttpHeaders.AUTHORIZATION, actor.bearer())
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

}
