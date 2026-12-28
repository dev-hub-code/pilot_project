package com.sealease.backend.privacy.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.bankaccount.service.BankAccountService;
import com.sealease.backend.document.service.DocumentService;
import com.sealease.backend.support.IntegrationTest;
import com.sealease.backend.support.InvestorFixtures;
import com.sealease.backend.support.OfferingFixtures;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Personal data is deleted once its retention period is over, and not before. The test profile keeps enquiries and
 * profiles for a year, support conversations for two and records for eight.
 */
@IntegrationTest
class DataErasureIntegrationTest {

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private DataErasure erasure;
	@Autowired
	private TransactionTemplate transactions;
	@Autowired
	private DocumentService documents;
	@Autowired
	private BankAccountService bankAccounts;
	@Autowired
	private AuditService audit;
	@Autowired
	private Clock clock;
	@MockitoBean
	private JavaMailSender mail;

	private TestApi api;
	private InvestorFixtures investors;
	private Account officer;

	@BeforeEach
	void setUp() throws Exception {
		api = new TestApi(mvc, jdbc);
		investors = new InvestorFixtures(mvc, jdbc, api);
		officer = api.staff("COMPLIANCE_MANAGER");
	}

	@Test
	void enquiriesGoAfterAYearWithoutContact() {
		UUID old = enquiry("13 months");
		UUID recent = enquiry("11 months");
		UUID stillInTouch = enquiry("13 months");
		jdbc.update("INSERT INTO lead_activities (id, lead_id, activity_type, body, created_at) VALUES (gen_random_uuid(), ?, 'CALL', 'Spoke', now())",
				stillInTouch);
		jdbc.update("""
				INSERT INTO lead_activities (id, lead_id, activity_type, body, created_at)
				VALUES (gen_random_uuid(), ?, 'NOTE', 'Asked about plans', now() - interval '13 months')""", old);

		erasure.run();

		assertThat(count("leads", "id", old)).isZero();
		assertThat(count("leads", "id", recent)).isEqualTo(1);
		assertThat(count("leads", "id", stillInTouch)).isEqualTo(1);
		assertThat(api.auditCount("PERSONAL_DATA_ERASED", old)).isEqualTo(1);
	}

	@Test
	void nothingIsDeletedWhileSwitchedOffButStaffSeeWhatWouldBe() {
		UUID old = enquiry("13 months");
		DataErasure off = new DataErasure(jdbc, transactions, new RetentionProperties(false, Period.ofYears(1), null, null, null),
				documents, bankAccounts, audit, clock);
		assertThat(off.run().total()).isZero();
		assertThat(off.status().due().enquiries()).isPositive();
		assertThat(count("leads", "id", old)).isEqualTo(1);
	}

	@Test
	void supportConversationsAreBlankedTwoYearsAfterClosing() throws Exception {
		Account investor = api.register();
		UUID old = closedTicket(investor, "25 months");
		UUID recent = closedTicket(investor, "23 months");

		erasure.run();

		assertThat(jdbc.queryForObject("SELECT subject FROM support_tickets WHERE id = ?", String.class, old)).isEqualTo("Deleted");
		assertThat(jdbc.queryForObject("SELECT body FROM ticket_messages WHERE ticket_id = ?", String.class, old)).isEqualTo("Deleted");
		assertThat(jdbc.queryForObject("SELECT body FROM ticket_messages WHERE ticket_id = ?", String.class, recent)).isEqualTo("My secret");
	}

	@Test
	void theAppendOnlyTablesStillRefuseEveryOtherChange() throws Exception {
		Account investor = api.register();
		UUID ticket = closedTicket(investor, "1 month");
		assertThatThrownBy(() -> jdbc.update("UPDATE ticket_messages SET body = 'x' WHERE ticket_id = ?", ticket))
			.hasMessageContaining("append-only");
		assertThatThrownBy(() -> erasing("UPDATE ticket_messages SET internal = NOT internal, from_staff = TRUE WHERE ticket_id = ?", ticket))
			.hasMessageContaining("append-only");
		assertThatThrownBy(() -> erasing("DELETE FROM ticket_messages WHERE ticket_id = ?", ticket)).hasMessageContaining("append-only");
		assertThatThrownBy(() -> erasing("UPDATE audit_logs SET action = 'LOGOUT' WHERE actor_user_id = ?", investor.id()))
			.hasMessageContaining("append-only");
		assertThatThrownBy(() -> erasing("UPDATE audit_logs SET new_value = '{}' WHERE entity_id = ?::text AND new_value ?? 'email'", investor.id()))
			.hasMessageContaining("append-only");
	}

	@Test
	void aClosedAccountIsErasedInTwoSteps() throws Exception {
		Account investor = investors.approvedInvestor();
		UUID product = new OfferingFixtures(mvc, api.admin()).plan();
		String order = investors.invest(investor, product, OfferingFixtures.LOT);
		UUID request = askForDeletion(investor);
		jdbc.update("INSERT INTO investor_notes (user_id, author_id, body, created_at) VALUES (?, ?, 'Prefers calls', now())",
				investor.id(), investor.id());
		jdbc.update("""
				INSERT INTO investor_follow_ups (user_id, subject, due_on, created_by, created_at)
				VALUES (?, 'Call', current_date, ?, now())""", investor.id(), investor.id());

		// A running investment holds the account open.
		complete(request).andExpect(status().is4xxClientError()).andExpect(jsonPath("$.message").value(containsString("running investment")));
		jdbc.update("UPDATE holdings SET status = 'MATURED', matured_at = now() WHERE user_id = ?", investor.id());
		emptyWallet(investor.id());
		complete(request).andExpect(status().isNoContent());

		assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, investor.id())).isEqualTo("DISABLED");
		SentMail told = SentMail.lastTo(mail, investor.email());
		assertThat(told.subject()).contains("closed");
		assertThat(told.text()).contains("We are closing it now.").contains("until at least");

		erasure.run();
		assertThat(email(investor.id())).as("not before its year is over").isEqualTo(investor.email());

		closedAgo(investor.id(), "13 months");
		erasure.run();
		assertThat(email(investor.id())).endsWith("@deleted.invalid");
		assertThat(jdbc.queryForMap("SELECT phone, address_line1 FROM user_profiles WHERE user_id = ?", investor.id()).values())
			.containsOnlyNulls();
		assertThat(count("auth_sessions", "user_id", investor.id())).isZero();
		assertThat(count("notifications", "user_id", investor.id())).isZero();
		assertThat(count("investor_notes", "user_id", investor.id())).isZero();
		assertThat(count("investor_follow_ups", "user_id", investor.id())).isZero();
		assertThat(buyer(investor.id())).as("invoices are kept for longer").isEqualTo(investor.email());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM stored_documents WHERE owner_user_id = ?", Integer.class, investor.id()))
			.as("the bank proof is kept for longer").isPositive();

		// Nine years on from the closing and from the last investment.
		closedAgo(investor.id(), "9 years");
		erasure.run();
		assertThat(buyer(investor.id())).as("counted from the end of the last investment, not the closing").isEqualTo(investor.email());
		jdbc.update("UPDATE holdings SET lease_starts_on = lease_starts_on - 5000, lease_ends_on = lease_ends_on - 5000 WHERE user_id = ?",
				investor.id());
		jdbc.update("UPDATE payments SET settled_at = settled_at - interval '9 years' WHERE user_id = ?", investor.id());
		erasure.run();

		assertThat(buyer(investor.id())).isEqualTo("Deleted");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM stored_documents WHERE owner_user_id = ?", Integer.class, investor.id())).isZero();
		Map<String, Object> bank = jdbc.queryForMap("SELECT account_holder_name, account_number_last4, status FROM bank_accounts WHERE user_id = ?",
				investor.id());
		assertThat(bank.values()).containsExactlyInAnyOrder("Deleted", "0000", "REMOVED");
		assertThat(jdbc.queryForObject("SELECT first_name || ' ' || last_name FROM users WHERE id = ?", String.class, investor.id()))
			.isEqualTo("Deleted account");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM lease_agreements WHERE user_id = ? AND body <> 'Deleted'", Integer.class,
				investor.id())).isZero();
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM audit_logs WHERE (actor_user_id = ? AND ip_address IS NOT NULL) OR new_value::text LIKE ?""",
				Integer.class, investor.id(), "%" + investor.email() + "%")).isZero();
		// The order and its amounts stay, and staff can still open the account.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM orders WHERE id = ? AND total_amount > 0", Integer.class, UUID.fromString(order)))
			.isEqualTo(1);
		for (String page : new String[] { "", "/bank-accounts", "/kyc", "/referrals" }) {
			mvc.perform(get("/api/v1/admin/users/" + investor.id() + page).header(HttpHeaders.AUTHORIZATION, api.admin().bearer()))
				.andExpect(status().isOk());
		}
		assertThat(erasure.status().due().profiles() + erasure.status().due().records()).isZero();
	}

	@Test
	void someoneWithNoRecordsIsErasedWhole() throws Exception {
		Account investor = api.register();
		complete(askForDeletion(investor)).andExpect(status().isNoContent());
		closedAgo(investor.id(), "13 months");
		erasure.run();
		assertThat(jdbc.queryForObject("SELECT last_name FROM users WHERE id = ?", String.class, investor.id())).isEqualTo("account");
		// Their address is free to sign up with again.
		assertThat(api.registerResult(investor.email(), null).getResponse().getStatus()).isLessThan(300);
	}

	@Test
	void enablingAnAccountTakesTheClosingBackUntilItIsErased() throws Exception {
		Account investor = api.register();
		complete(askForDeletion(investor)).andExpect(status().isNoContent());
		enable(investor.id()).andExpect(status().isOk());
		assertThat(count("privacy_closures", "user_id", investor.id())).isZero();

		complete(askForDeletion(api.login(investor.email(), TestApi.PASSWORD))).andExpect(status().isNoContent());
		closedAgo(investor.id(), "13 months");
		erasure.run();
		enable(investor.id()).andExpect(status().is4xxClientError()).andExpect(jsonPath("$.message").value(containsString("cannot be opened again")));
	}

	@Test
	void staffSeeWhereADeletionStands() throws Exception {
		Account investor = api.register();
		deletion(officer, investor).andExpect(status().isOk()).andExpect(jsonPath("$.requestedAt").isEmpty())
			.andExpect(jsonPath("$.closedAt").isEmpty());
		UUID request = askForDeletion(investor);
		deletion(officer, investor).andExpect(jsonPath("$.requestedAt").isNotEmpty()).andExpect(jsonPath("$.requestDueAt").isNotEmpty());
		complete(request).andExpect(status().isNoContent());
		LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata")));
		deletion(officer, investor).andExpect(jsonPath("$.requestedAt").isEmpty())
			.andExpect(jsonPath("$.profileErasedAfter").value(today.plusYears(1).toString()))
			.andExpect(jsonPath("$.recordsErasedAfter").value(today.plusYears(8).toString()))
			.andExpect(jsonPath("$.profileErasedAt").isEmpty());
		closedAgo(investor.id(), "13 months");
		erasure.run();
		deletion(officer, investor).andExpect(jsonPath("$.profileErasedAt").isNotEmpty());

		deletion(api.register(), investor).andExpect(status().isForbidden());
		deletion(api.staff("SUPPORT"), officer).andExpect(status().isNotFound());
	}

	@Test
	void staffBlockAnAccountOnlyBySuspendingIt() throws Exception {
		mvc.perform(post("/api/v1/admin/users/" + api.register().id() + "/disable").header(HttpHeaders.AUTHORIZATION, api.admin().bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isNotFound());
	}

	@Test
	void anEmployeesAccountIsNotClosedThisWay() throws Exception {
		Account employee = api.staff("SUPPORT");
		complete(askForDeletion(employee)).andExpect(status().is4xxClientError())
			.andExpect(jsonPath("$.message").value(containsString("employee")));
	}

	@Test
	void privacyStaffSeeThePeriods() throws Exception {
		mvc.perform(get("/api/v1/admin/privacy-retention").header(HttpHeaders.AUTHORIZATION, officer.bearer()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.records").value("8 years")).andExpect(jsonPath("$.enabled").value(true));
		mvc.perform(get("/api/v1/admin/privacy-retention").header(HttpHeaders.AUTHORIZATION, api.register().bearer()))
			.andExpect(status().isForbidden());
	}

	private UUID enquiry(String age) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO leads (id, reference, first_name, email, source, interest, stage, created_at, updated_at)
				VALUES (?, ?, 'Asha', ?, 'STAFF', 'UNSURE', 'NEW', now() - ?::interval, now() - ?::interval)""", id,
				"T-" + id.toString().substring(0, 12), "lead-" + id + "@example.com", age, age);
		return id;
	}

	private UUID closedTicket(Account investor, String age) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO support_tickets (id, reference, user_id, subject, category, status, priority, first_response_due_at,
				    last_message_at, closed_at, created_at, updated_at)
				VALUES (?, ?, ?, 'Help', 'PRIVACY', 'CLOSED', 'NORMAL', now(), now(), now() - ?::interval, now(), now())""", id,
				"TST-" + id.toString().substring(0, 8), investor.id(), age);
		jdbc.update("""
				INSERT INTO ticket_messages (id, ticket_id, author_id, from_staff, internal, body, created_at)
				VALUES (gen_random_uuid(), ?, ?, FALSE, FALSE, 'My secret', now())""", id, investor.id());
		return id;
	}

	private void erasing(String sql, Object arg) {
		transactions.executeWithoutResult(tx -> {
			jdbc.queryForObject("SELECT set_config('sealease.privacy_erasure', 'on', true)", String.class);
			jdbc.update(sql, arg);
		});
	}

	private UUID askForDeletion(Account who) throws Exception {
		return UUID.fromString(JsonPath.read(mvc.perform(post("/api/v1/users/me/privacy/requests").header(HttpHeaders.AUTHORIZATION, who.bearer())
				.contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"DELETION\"}")).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString(), "$.requests[0].id"));
	}

	private ResultActions complete(UUID request) throws Exception {
		return mvc.perform(post("/api/v1/admin/privacy-requests/" + request + "/complete").header(HttpHeaders.AUTHORIZATION, officer.bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"response\":\"We are closing it now.\"}"));
	}

	private ResultActions enable(UUID userId) throws Exception {
		return mvc.perform(post("/api/v1/admin/users/" + userId + "/enable").header(HttpHeaders.AUTHORIZATION, api.admin().bearer())
			.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"They changed their mind\"}"));
	}

	private ResultActions deletion(Account viewer, Account of) throws Exception {
		return mvc.perform(get("/api/v1/admin/users/" + of.id() + "/deletion").header(HttpHeaders.AUTHORIZATION, viewer.bearer()));
	}

	private void closedAgo(UUID userId, String age) {
		jdbc.update("UPDATE privacy_closures SET closed_at = now() - ?::interval WHERE user_id = ?", age, userId);
	}

	/** As if everything earned had been withdrawn. */
	private void emptyWallet(UUID userId) {
		jdbc.update("DELETE FROM ledger_account_totals WHERE account_id IN (SELECT id FROM ledger_accounts WHERE owner_user_id = ?)", userId);
	}

	private String email(UUID userId) {
		return jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
	}

	private String buyer(UUID userId) {
		return jdbc.queryForObject("SELECT buyer_email FROM invoices WHERE user_id = ?", String.class, userId);
	}

	private int count(String table, String column, UUID id) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, id);
	}

}
