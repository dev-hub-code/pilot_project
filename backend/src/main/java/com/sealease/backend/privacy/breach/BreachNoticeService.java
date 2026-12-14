package com.sealease.backend.privacy.breach;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.common.mail.BrandedEmail;
import com.sealease.backend.user.dto.UserAccount;
import com.sealease.backend.user.service.UserAccountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells the people a data breach affects about it, by email and, if they have an account, in the app. A notice is
 * written as a draft, tried on oneself, then sent; sending fixes the list of people, and a job emails them one by one
 * ({@link #sendDue}), so a restart or a mail outage loses nobody. It goes to everyone on the list whatever their
 * notification settings, and also to closed accounts.
 */
@Service
public class BreachNoticeService {

	/** From becoming aware of a breach to the detailed report to the Board (DPDP Rules, 2025, rule 7(2)). */
	static final Duration BOARD_REPORT_WITHIN = Duration.ofHours(72);
	static final int MAX_ATTEMPTS = 5;

	private static final Logger log = LoggerFactory.getLogger(BreachNoticeService.class);
	private static final String ENTITY = "PRIVACY_BREACH";
	private static final Duration RETRY_AFTER = Duration.ofMinutes(5);

	/** Everyone whose email address the platform holds, once each; their account first. Demo accounts are not people. */
	private static final String PEOPLE = """
			SELECT DISTINCT ON (email) email, user_id, first_name FROM (
			    SELECT u.email, u.id AS user_id, u.first_name, 1 AS place FROM users u
			    WHERE u.email NOT LIKE '%@deleted.invalid' AND NOT EXISTS (SELECT 1 FROM demo_accounts d WHERE d.user_id = u.id)
			    UNION ALL SELECT lower(l.email), NULL, l.first_name, 2 FROM leads l WHERE l.email IS NOT NULL
			    UNION ALL SELECT lower(i.email), NULL, i.first_name, 3 FROM investor_invitations i
			    WHERE i.email NOT LIKE '%@deleted.invalid') known
			ORDER BY email, place""";

	private static final String SELECT = """
			SELECT b.*, trim(concat_ws(' ', c.first_name, c.last_name)) AS creator, trim(concat_ws(' ', s.first_name, s.last_name)) AS sender,
			       (SELECT count(*) FROM privacy_breach_recipients r WHERE r.breach_id = b.id) AS recipients,
			       (SELECT count(*) FROM privacy_breach_recipients r WHERE r.breach_id = b.id AND r.status = 'SENT') AS sent,
			       (SELECT count(*) FROM privacy_breach_recipients r WHERE r.breach_id = b.id AND r.status = 'FAILED') AS failed
			FROM privacy_breaches b JOIN users c ON c.id = b.created_by LEFT JOIN users s ON s.id = b.sent_by
			""";

	private final JdbcTemplate jdbc;
	private final UserAccountService accounts;
	private final AuditService audit;
	private final JavaMailSender mail;
	private final Clock clock;
	private final String from;
	private final String appUrl;

	public BreachNoticeService(JdbcTemplate jdbc, UserAccountService accounts, AuditService audit, JavaMailSender mail, Clock clock,
			@Value("${app.notifications.email.from}") String from, @Value("${app.notifications.email.app-url}") String appUrl) {
		this.jdbc = jdbc;
		this.accounts = accounts;
		this.audit = audit;
		this.mail = mail;
		this.clock = clock;
		this.from = from;
		this.appUrl = appUrl.replaceAll("/+$", "");
	}

	@Transactional(readOnly = true)
	public List<BreachView> list() {
		return jdbc.query(SELECT + " ORDER BY b.created_at DESC", (rs, i) -> view(rs));
	}

	@Transactional(readOnly = true)
	public BreachView get(UUID id) {
		return jdbc.query(SELECT + " WHERE b.id = ?", (rs, i) -> view(rs), id).stream().findFirst()
			.orElseThrow(() -> new ResourceNotFoundException("Breach notice", id));
	}

	@Transactional
	public BreachView create(UUID actorId, BreachNotice notice) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO privacy_breaches (id, title, discovered_at, what_happened, consequences, our_measures, your_steps, contact,
				    audience, chosen_emails, status, created_by, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?)""", id, notice.title().strip(), Timestamp.from(notice.discoveredAt()),
				notice.whatHappened().strip(), notice.consequences().strip(), notice.ourMeasures().strip(), notice.yourSteps().strip(),
				notice.contact().strip(), notice.audience().name(), chosen(notice), actorId, Timestamp.from(clock.instant()));
		return get(id);
	}

	@Transactional
	public BreachView update(UUID id, BreachNotice notice) {
		int updated = jdbc.update("""
				UPDATE privacy_breaches SET title = ?, discovered_at = ?, what_happened = ?, consequences = ?, our_measures = ?,
				    your_steps = ?, contact = ?, audience = ?, chosen_emails = ?
				WHERE id = ? AND status = 'DRAFT'""", notice.title().strip(), Timestamp.from(notice.discoveredAt()),
				notice.whatHappened().strip(), notice.consequences().strip(), notice.ourMeasures().strip(), notice.yourSteps().strip(),
				notice.contact().strip(), notice.audience().name(), chosen(notice), id);
		requireDraft(updated, id);
		return get(id);
	}

	@Transactional
	public void delete(UUID id) {
		requireDraft(jdbc.update("DELETE FROM privacy_breaches WHERE id = ? AND status = 'DRAFT'", id), id);
	}

	/** Emails the draft to the person asking, as the people affected would get it. */
	public void test(UUID actorId, UUID id) {
		UserAccount me = accounts.getAccount(actorId);
		try {
			mail.send(email(get(id).notice(), me.firstName()).message(from, me.email()));
		}
		catch (MailException ex) {
			log.warn("The test of breach notice {} could not be sent", id, ex);
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "The test email could not be sent. Check the email settings before sending this to anyone");
		}
	}

	/** Fixes who it goes to and starts sending. It cannot be changed or stopped after this. */
	@Transactional
	public BreachView send(UUID actorId, UUID id, int expectedRecipients) {
		Timestamp now = Timestamp.from(clock.instant());
		// Locks the draft: a second click finds it sent.
		Optional<BreachAudience> draft = jdbc.query("SELECT audience FROM privacy_breaches WHERE id = ? AND status = 'DRAFT' FOR UPDATE",
				(rs, i) -> BreachAudience.valueOf(rs.getString(1)), id).stream().findFirst();
		requireDraft(draft.isPresent() ? 1 : 0, id);
		List<Object[]> people = people(draft.get(), jdbc.queryForObject("SELECT chosen_emails FROM privacy_breaches WHERE id = ?",
				String.class, id));
		if (people.isEmpty()) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "There is no one to send this to");
		}
		if (people.size() != expectedRecipients) {
			throw new BusinessException(ErrorCode.CONFLICT,
					"This now goes to " + people.size() + " people, not " + expectedRecipients + ". Check, and send it again");
		}
		jdbc.batchUpdate("""
				INSERT INTO privacy_breach_recipients (id, breach_id, email, user_id, first_name, status, next_attempt_at)
				VALUES (gen_random_uuid(), ?, ?, ?, ?, 'PENDING', ?)""",
				people.stream().map(p -> new Object[] { id, p[0], p[1], p[2], now }).toList());
		jdbc.update("UPDATE privacy_breaches SET status = 'SENT', sent_by = ?, sent_at = ?, chosen_emails = NULL WHERE id = ?", actorId,
				now, id);
		jdbc.update("""
				INSERT INTO notifications (id, user_id, type, title, body, created_at)
				SELECT gen_random_uuid(), r.user_id, 'DATA_BREACH', b.title,
				       left('We emailed you about a breach of your personal data. ' || b.what_happened, 800) || E'\\n\\nQuestions: ' || left(b.contact, 150), ?
				FROM privacy_breach_recipients r JOIN privacy_breaches b ON b.id = r.breach_id
				WHERE b.id = ? AND r.user_id IS NOT NULL""", now, id);
		audit.record(AuditRecord.of(actorId, AuditAction.BREACH_NOTICE_SENT, ENTITY, id)
			.withNewValue(Map.of("audience", draft.get(), "recipients", people.size())));
		return get(id);
	}

	/** Tries those who could not be emailed again. */
	@Transactional
	public BreachView retryFailed(UUID id) {
		jdbc.update("""
				UPDATE privacy_breach_recipients SET status = 'PENDING', attempts = 0, next_attempt_at = ?
				WHERE breach_id = ? AND status = 'FAILED'""", Timestamp.from(clock.instant()), id);
		return get(id);
	}

	/**
	 * Emails everyone due one. Each is claimed before sending, by pushing their next try back, so two instances never
	 * email the same person at once and a crash mid-send only means one more try. Returns how many were emailed.
	 */
	public int sendDue() {
		int sent = 0;
		Optional<Recipient> next;
		while ((next = claim()).isPresent()) {
			Recipient r = next.get();
			try {
				mail.send(email(get(r.breachId()).notice(), r.firstName()).message(from, r.email()));
				jdbc.update("UPDATE privacy_breach_recipients SET status = 'SENT', sent_at = ? WHERE id = ?",
						Timestamp.from(clock.instant()), r.id());
				sent++;
			}
			catch (MailException ex) {
				log.warn("Breach notice {} could not be emailed to recipient {} (try {})", r.breachId(), r.id(), r.attempts(), ex);
				if (r.attempts() >= MAX_ATTEMPTS) {
					jdbc.update("UPDATE privacy_breach_recipients SET status = 'FAILED' WHERE id = ?", r.id());
				}
			}
		}
		return sent;
	}

	private record Recipient(UUID id, UUID breachId, String email, String firstName, int attempts) {
	}

	private Optional<Recipient> claim() {
		Instant now = clock.instant();
		return jdbc.query("""
				UPDATE privacy_breach_recipients SET attempts = attempts + 1, next_attempt_at = ?
				WHERE id = (SELECT id FROM privacy_breach_recipients WHERE status = 'PENDING' AND next_attempt_at <= ?
				            ORDER BY next_attempt_at, id LIMIT 1 FOR UPDATE SKIP LOCKED)
				RETURNING id, breach_id, email, first_name, attempts""",
				(rs, i) -> new Recipient(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getInt(5)),
				Timestamp.from(now.plus(RETRY_AFTER)), Timestamp.from(now)).stream().findFirst();
	}

	private BrandedEmail email(BreachNotice notice, String firstName) {
		BrandedEmail.Builder email = BrandedEmail.builder(notice.title(), appUrl)
			.preheader("This is about your personal data. Please read it.")
			.greeting(firstName == null ? "there" : firstName)
			.paragraph("We are writing to tell you about a breach of security that affects your personal data.");
		section(email, "What happened", notice.whatHappened());
		section(email, "What it may mean for you", notice.consequences());
		section(email, "What we are doing", notice.ourMeasures());
		section(email, "What you can do", notice.yourSteps());
		section(email, "Who to ask", notice.contact());
		return email.note("SeaLease will never ask for your password or a sign-in code by email or phone.").build();
	}

	private static void section(BrandedEmail.Builder email, String heading, String text) {
		List<String> lines = text.lines().filter(line -> !line.isBlank()).toList();
		email.paragraph(heading + ": " + lines.getFirst());
		lines.stream().skip(1).forEach(email::paragraph);
	}

	/** The listed addresses, one a line; {@code null} for the other audiences. Addresses the platform does not know are refused. */
	private String chosen(BreachNotice notice) {
		if (notice.audience() != BreachAudience.CHOSEN) {
			return null;
		}
		List<String> emails = emails(notice.chosenEmails());
		if (emails.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "List the email addresses of the people affected");
		}
		List<String> known = people(BreachAudience.CHOSEN, String.join("\n", emails)).stream().map(p -> (String) p[0]).toList();
		List<String> unknown = emails.stream().filter(e -> !known.contains(e)).toList();
		if (!unknown.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, unknown.size() + " of these are not anyone we hold data about: "
					+ String.join(", ", unknown.subList(0, Math.min(5, unknown.size()))) + (unknown.size() > 5 ? "…" : ""));
		}
		return String.join("\n", emails);
	}

	private static List<String> emails(String text) {
		return text == null ? List.of()
				: Arrays.stream(text.split("[\\s,;]+")).filter(e -> !e.isBlank()).map(e -> e.toLowerCase(Locale.ROOT)).distinct().toList();
	}

	/** Email, account id ({@code null} without one) and first name of each person it goes to. */
	private List<Object[]> people(BreachAudience audience, String chosenEmails) {
		String filter = switch (audience) {
			case EVERYONE -> "";
			case ACCOUNTS -> " WHERE user_id IS NOT NULL";
			case CHOSEN -> " WHERE email = ANY (string_to_array(?, E'\\n'))";
		};
		Object[] args = audience == BreachAudience.CHOSEN ? new Object[] { chosenEmails } : new Object[0];
		return jdbc.query("SELECT email, user_id, first_name FROM (" + PEOPLE + ") people" + filter,
				(rs, i) -> new Object[] { rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3) }, args);
	}

	private void requireDraft(int found, UUID id) {
		if (found == 0) {
			get(id);
			throw new BusinessException(ErrorCode.CONFLICT, "This notice has already been sent");
		}
	}

	private BreachView view(ResultSet rs) throws SQLException {
		BreachAudience audience = BreachAudience.valueOf(rs.getString("audience"));
		String chosen = rs.getString("chosen_emails");
		Timestamp sentAt = rs.getTimestamp("sent_at");
		Instant discovered = rs.getTimestamp("discovered_at").toInstant();
		BreachNotice notice = new BreachNotice(rs.getString("title"), discovered, rs.getString("what_happened"),
				rs.getString("consequences"), rs.getString("our_measures"), rs.getString("your_steps"), rs.getString("contact"),
				audience, chosen);
		return new BreachView(rs.getObject("id", UUID.class), notice, discovered.plus(BOARD_REPORT_WITHIN),
				sentAt == null ? people(audience, chosen).size() : rs.getInt("recipients"), rs.getInt("sent"), rs.getInt("failed"),
				rs.getTimestamp("created_at").toInstant(), rs.getString("creator"), sentAt == null ? null : sentAt.toInstant(),
				sentAt == null ? null : rs.getString("sender"));
	}

}
