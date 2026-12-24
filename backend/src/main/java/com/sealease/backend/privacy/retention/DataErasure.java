package com.sealease.backend.privacy.retention;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.bankaccount.service.BankAccountService;
import com.sealease.backend.document.service.DocumentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Deletes personal data that has been kept for its retention period ({@link RetentionProperties}). Each enquiry,
 * support request and person is its own transaction: one that fails is logged, left whole and tried again next day.
 *
 * <p>Rows that money or other people's records hang on (orders, payments, withdrawals, the ledger, agreements) stay,
 * without the personal data in them. The append-only tables let a transaction blank those columns, and no others, only
 * while {@code sealease.privacy_erasure} is on (V39).
 */
@Service
public class DataErasure {

	private static final Logger log = LoggerFactory.getLogger(DataErasure.class);

	/** Put in place of text that may not be empty. */
	static final String GONE = "Deleted";

	private static final String ENQUIRIES = """
			SELECT l.id FROM leads l
			WHERE l.user_id IS NULL AND l.stage <> 'WON'
			  AND greatest(l.updated_at, l.next_follow_up_at,
			               (SELECT max(a.created_at) FROM lead_activities a WHERE a.lead_id = l.id)) < ?""";
	private static final String INVITATIONS = """
			SELECT i.id FROM investor_invitations i
			WHERE i.accepted_at IS NULL AND greatest(i.expires_at, i.revoked_at) < ?""";
	private static final String SUPPORT = """
			SELECT t.id FROM support_tickets t WHERE t.status = 'CLOSED' AND t.closed_at < ? AND t.subject <> '%s'""".formatted(GONE);
	private static final String PROFILES = """
			SELECT u.id FROM privacy_closures c JOIN users u ON u.id = c.user_id
			WHERE c.profile_erased_at IS NULL AND c.closed_at < ? AND u.status = 'DISABLED' AND NOT %s""".formatted(AccountTies.ANY);
	/** From the closing or the last investment, payment or withdrawal; at once for someone who left no such records. */
	private static final String RECORDS = """
			SELECT u.id FROM privacy_closures c JOIN users u ON u.id = c.user_id
			WHERE c.profile_erased_at IS NOT NULL AND c.records_erased_at IS NULL AND u.status = 'DISABLED' AND NOT %s
			  AND (greatest(c.closed_at,
			                (SELECT max(h.lease_ends_on)::timestamptz FROM holdings h WHERE h.user_id = u.id),
			                (SELECT max(greatest(p.settled_at, p.refunded_at)) FROM payments p WHERE p.user_id = u.id),
			                (SELECT max(w.closed_at) FROM withdrawals w WHERE w.user_id = u.id)) < ?
			       OR NOT (EXISTS (SELECT 1 FROM kyc_submissions k WHERE k.user_id = u.id)
			               OR EXISTS (SELECT 1 FROM bank_accounts b WHERE b.user_id = u.id)
			               OR EXISTS (SELECT 1 FROM orders o WHERE o.user_id = u.id)))""".formatted(AccountTies.ANY);

	private final JdbcTemplate jdbc;
	private final TransactionTemplate transactions;
	private final RetentionProperties retention;
	private final DocumentService documents;
	private final BankAccountService bankAccounts;
	private final AuditService audit;
	private final Clock clock;

	public DataErasure(JdbcTemplate jdbc, TransactionTemplate transactions, RetentionProperties retention,
			DocumentService documents, BankAccountService bankAccounts, AuditService audit, Clock clock) {
		this.jdbc = jdbc;
		this.transactions = transactions;
		this.retention = retention;
		this.documents = documents;
		this.bankAccounts = bankAccounts;
		this.audit = audit;
		this.clock = clock;
	}

	/** The periods, and what is past them now. A person's records follow their profile, so they count only after it. */
	public RetentionStatus status() {
		return new RetentionStatus(retention.enabled(), words(retention.enquiries()), words(retention.support()),
				words(retention.account()), words(retention.records()),
				new RetentionStatus.Due(due(ENQUIRIES, retention.enquiries()).size() + due(INVITATIONS, retention.enquiries()).size(),
						due(SUPPORT, retention.support()).size(), due(PROFILES, retention.account()).size(),
						due(RECORDS, retention.records()).size()));
	}

	/** Deletes what is past its period; does nothing while deletion is switched off. Returns what was deleted. */
	public RetentionStatus.Due run() {
		if (!retention.enabled()) {
			return new RetentionStatus.Due(0, 0, 0, 0);
		}
		int enquiries = each(due(ENQUIRIES, retention.enquiries()), "ENQUIRY", this::eraseEnquiry)
				+ each(due(INVITATIONS, retention.enquiries()), "INVITATION",
						id -> jdbc.update("DELETE FROM investor_invitations WHERE id = ?", id));
		int support = each(due(SUPPORT, retention.support()), "SUPPORT_TICKET", this::eraseConversation);
		int profiles = each(due(PROFILES, retention.account()), "USER", this::eraseProfile);
		int records = each(due(RECORDS, retention.records()), "USER", this::eraseRecords);
		return new RetentionStatus.Due(enquiries, support, profiles, records);
	}

	private List<UUID> due(String sql, Period kept) {
		if (kept == null) {
			return List.of();
		}
		Timestamp before = Timestamp.from(clock.instant().atZone(ZoneOffset.UTC).minus(kept).toInstant());
		return jdbc.queryForList(sql, UUID.class, before);
	}

	private int each(List<UUID> ids, String entity, Consumer<UUID> erase) {
		int done = 0;
		for (UUID id : ids) {
			try {
				transactions.executeWithoutResult(tx -> {
					// Only for this transaction: the append-only tables then let their personal data be blanked.
					jdbc.queryForObject("SELECT set_config('sealease.privacy_erasure', 'on', true)", String.class);
					erase.accept(id);
					audit.record(AuditRecord.of(null, AuditAction.PERSONAL_DATA_ERASED, entity, id));
				});
				done++;
			}
			catch (RuntimeException ex) {
				log.error("Could not erase {} {}; it is left whole and tried again at the next run", entity, id, ex);
			}
		}
		return done;
	}

	private void eraseEnquiry(UUID leadId) {
		jdbc.update("DELETE FROM lead_activities WHERE lead_id = ?", leadId);
		jdbc.update("DELETE FROM leads WHERE id = ?", leadId);
	}

	/** The conversation goes; that there was a request, its kind and how quickly it was answered stays. */
	private void eraseConversation(UUID ticketId) {
		List<UUID> files = jdbc.queryForList("SELECT document_id FROM ticket_attachments WHERE ticket_id = ?", UUID.class, ticketId);
		jdbc.update("DELETE FROM ticket_attachments WHERE ticket_id = ?", ticketId);
		files.forEach(documents::delete);
		jdbc.update("UPDATE ticket_messages SET body = ? WHERE ticket_id = ?", GONE, ticketId);
		jdbc.update("UPDATE support_feedback SET comment = NULL WHERE ticket_id = ?", ticketId);
		jdbc.update("UPDATE support_escalations SET reason = ? WHERE ticket_id = ?", GONE, ticketId);
		jdbc.update("UPDATE support_tickets SET subject = ? WHERE id = ?", GONE, ticketId);
	}

	/** Everything that is not a record the law has us keep. The name stays with those records until they go too. */
	private void eraseProfile(UUID userId) {
		Timestamp now = Timestamp.from(clock.instant());
		String address = "deleted-" + userId + "@deleted.invalid";
		for (UUID lead : jdbc.queryForList("SELECT id FROM leads WHERE user_id = ?", UUID.class, userId)) {
			eraseEnquiry(lead);
		}
		jdbc.update("UPDATE investor_invitations SET email = ?, first_name = ?, last_name = ? WHERE accepted_user_id = ?", address,
				GONE, GONE, userId);
		jdbc.update("DELETE FROM refresh_tokens WHERE session_id IN (SELECT id FROM auth_sessions WHERE user_id = ?)", userId);
		for (String table : List.of("auth_sessions", "email_verification_tokens", "password_reset_codes", "mfa_challenges",
				"mfa_recovery_codes", "mfa_email_codes", "user_mfa", "notifications", "privacy_nominees", "investor_notes", "investor_follow_ups")) {
			jdbc.update("DELETE FROM " + table + " WHERE user_id = ?", userId);
		}
		jdbc.update("UPDATE privacy_requests SET details = NULL, response = NULL, recorded_note = NULL WHERE user_id = ?", userId);
		jdbc.update("UPDATE privacy_breach_recipients SET email = ?, first_name = NULL WHERE user_id = ?", address, userId);
		jdbc.update("UPDATE kb_article_feedback SET comment = NULL WHERE user_id = ?", userId);
		jdbc.update("DELETE FROM outbox_events WHERE aggregate_type = 'USER' AND aggregate_id = ? AND published_at IS NOT NULL",
				userId.toString());
		jdbc.update("""
				UPDATE user_profiles SET phone = NULL, phone_key = NULL, phone_country = NULL, address_line1 = NULL,
				    address_line2 = NULL, city = NULL, state_region = NULL, postal_code = NULL, country = NULL,
				    email_notifications = FALSE, sms_notifications = FALSE, version = version + 1, updated_at = ?
				WHERE user_id = ?""", now, userId);
		// "!" is no password's hash, so nothing signs in to it.
		jdbc.update("""
				UPDATE users SET email = ?, password_hash = '!', last_login_at = NULL, email_verified_at = NULL, mfa_enabled = FALSE,
				    must_change_password = FALSE, temporary_password_expires_at = NULL, version = version + 1, updated_at = ?
				WHERE id = ?""", address, now, userId);
		jdbc.update("UPDATE privacy_closures SET profile_erased_at = ? WHERE user_id = ?", now, userId);
	}

	private void eraseRecords(UUID userId) {
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.update("DELETE FROM kyc_documents WHERE submission_id IN (SELECT id FROM kyc_submissions WHERE user_id = ?)", userId);
		jdbc.update("DELETE FROM kyc_submissions WHERE user_id = ?", userId);
		bankAccounts.erase(userId);
		// Files on a support request go with it, by the support period.
		jdbc.queryForList("""
				SELECT d.id FROM stored_documents d WHERE d.owner_user_id = ?
				  AND NOT EXISTS (SELECT 1 FROM ticket_attachments a WHERE a.document_id = d.id)""", UUID.class, userId)
			.forEach(documents::delete);

		jdbc.update("""
				UPDATE withdrawals SET bank_holder_name = CASE WHEN bank_holder_name IS NULL THEN NULL ELSE ? END, bank_name = NULL,
				    bank_account_last4 = CASE WHEN bank_account_last4 IS NULL THEN NULL ELSE '0000' END
				WHERE user_id = ?""", GONE, userId);
		jdbc.update("UPDATE withdrawal_notes SET body = ? WHERE withdrawal_id IN (SELECT id FROM withdrawals WHERE user_id = ?)",
				GONE, userId);
		jdbc.update("""
				UPDATE withdrawal_events SET reason = NULL WHERE reason IS NOT NULL
				  AND withdrawal_id IN (SELECT id FROM withdrawals WHERE user_id = ?)""", userId);
		jdbc.update("UPDATE payout_webhook_events SET payload = '{}' WHERE withdrawal_id IN (SELECT id FROM withdrawals WHERE user_id = ?)",
				userId);
		jdbc.update("UPDATE invoices SET buyer_name = ?, buyer_email = ?, buyer_address = NULL WHERE user_id = ?", GONE, GONE, userId);
		jdbc.update("UPDATE lease_agreements SET body = ? WHERE user_id = ?", GONE, userId);
		jdbc.update("""
				UPDATE lease_agreement_acceptances SET ip_address = NULL, user_agent = NULL,
				    body = CASE WHEN body IS NULL THEN NULL ELSE ? END WHERE user_id = ?""", GONE, userId);
		// What they did and when stays in the audit log; their addresses do not.
		jdbc.update("""
				UPDATE audit_logs SET ip_address = NULL, user_agent = NULL
				WHERE actor_user_id = ? AND (ip_address IS NOT NULL OR user_agent IS NOT NULL)""", userId);
		jdbc.update("""
				UPDATE audit_logs SET new_value = new_value - 'email'
				WHERE entity_type = 'USER' AND entity_id = ? AND jsonb_typeof(new_value) = 'object' AND new_value ?? 'email'""",
				userId.toString());

		jdbc.update("""
				UPDATE user_profiles SET date_of_birth = NULL, nationality = NULL, tax_residency_country = NULL, tax_id_encrypted = NULL,
				    tax_id_last4 = NULL, version = version + 1, updated_at = ?
				WHERE user_id = ?""", now, userId);
		jdbc.update("""
				UPDATE users SET first_name = ?, last_name = 'account', status_reason = NULL, version = version + 1, updated_at = ?
				WHERE id = ?""", GONE, now, userId);
		jdbc.update("UPDATE privacy_closures SET records_erased_at = ? WHERE user_id = ?", now, userId);
	}

	/** "8 years", "1 year 6 months", "400 days". */
	static String words(Period period) {
		if (period == null) {
			return null;
		}
		List<String> parts = new ArrayList<>();
		add(parts, period.getYears(), "year");
		add(parts, period.getMonths(), "month");
		add(parts, period.getDays(), "day");
		return String.join(" ", parts);
	}

	private static void add(List<String> parts, int count, String unit) {
		if (count != 0) {
			parts.add(count + " " + unit + (count == 1 ? "" : "s"));
		}
	}

}
