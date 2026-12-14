package com.sealease.backend.privacy.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.common.ratelimit.FixedWindowRateLimiter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Everything the platform holds about one person, for them to download (DPDP Act, 2023, section 11). Identity and bank
 * numbers appear as their last four digits, so a stolen session or a mislaid file does not give them away. Staff notes
 * on a support request, and anything about other people, are left out.
 */
@Service
public class PersonalDataExport {

	/** Section name to the query that fills it, each taking the person's id once. */
	private static final Map<String, String> SECTIONS = new LinkedHashMap<>();

	static {
		SECTIONS.put("account", """
				SELECT email, first_name, last_name, status, email_verified_at, last_login_at, created_at, terms_version,
				    terms_accepted_at
				FROM users WHERE id = ?""");
		SECTIONS.put("profile", """
				SELECT phone, date_of_birth, nationality, address_line1, address_line2, city, state_region, postal_code, country,
				    tax_residency_country, tax_id_last4, kyc_status, email_notifications, sms_notifications
				FROM user_profiles WHERE user_id = ?""");
		SECTIONS.put("privacyConsents", """
				SELECT notice_version, source, agreed_at, withdrawn_at FROM privacy_consents WHERE user_id = ? ORDER BY agreed_at""");
		SECTIONS.put("privacyRequests", """
				SELECT request_type, status, details, created_at, due_at, closed_at, response
				FROM privacy_requests WHERE user_id = ? ORDER BY created_at""");
		SECTIONS.put("nominee", "SELECT name, relationship, phone, email, updated_at FROM privacy_nominees WHERE user_id = ?");
		SECTIONS.put("identityVerification", """
				SELECT status, legal_first_name, legal_last_name, date_of_birth, nationality, aadhaar_number_last4,
				    pan_number_last4, submitted_at, reviewed_at, rejection_reason
				FROM kyc_submissions WHERE user_id = ? ORDER BY submitted_at""");
		SECTIONS.put("uploadedFiles", """
				SELECT purpose, content_type, size_bytes, created_at FROM stored_documents WHERE owner_user_id = ? ORDER BY created_at""");
		SECTIONS.put("bankAccounts", """
				SELECT account_holder_name, bank_name, country, currency, account_number_last4, status, is_primary, created_at,
				    removed_at
				FROM bank_accounts WHERE user_id = ? ORDER BY created_at""");
		SECTIONS.put("orders", """
				SELECT order_number, status, currency, total_amount, created_at, confirmed_at, closed_at, close_reason
				FROM orders WHERE user_id = ? ORDER BY created_at""");
		SECTIONS.put("payments", """
				SELECT method, amount, currency, status, deposit_reference, created_at, settled_at, refunded_at, refund_reason
				FROM payments WHERE user_id = ? ORDER BY created_at""");
		SECTIONS.put("investments", """
				SELECT amount, currency, monthly_rent_percent, tenure_months, lease_starts_on, lease_ends_on, status, created_at
				FROM holdings WHERE user_id = ? ORDER BY created_at""");
		SECTIONS.put("agreements", """
				SELECT agreement_number, title, generated_at FROM lease_agreements WHERE user_id = ? ORDER BY generated_at""");
		SECTIONS.put("invoices", """
				SELECT invoice_number, total_amount, currency, buyer_name, buyer_email, buyer_address, issued_at
				FROM invoices WHERE user_id = ? ORDER BY issued_at""");
		SECTIONS.put("withdrawals", """
				SELECT reference, amount, currency, status, balance, payout_method, bank_holder_name, bank_name,
				    bank_account_last4, created_at, closed_at
				FROM withdrawals WHERE user_id = ? ORDER BY created_at""");
		SECTIONS.put("returnsByMonth", """
				SELECT to_char(day, 'YYYY-MM') AS month, currency, sum(rent_amount + capital_amount) AS amount
				FROM rent_credits WHERE user_id = ? GROUP BY 1, 2 ORDER BY 1, 2""");
		SECTIONS.put("referral", "SELECT created_at AS joined_by_referral_at FROM referrals WHERE user_id = ?");
		SECTIONS.put("supportRequests", """
				SELECT reference, subject, category, status, created_at, closed_at
				FROM support_tickets WHERE user_id = ? ORDER BY created_at""");
		SECTIONS.put("supportMessages", """
				SELECT t.reference, CASE WHEN m.from_staff THEN 'SeaLease' ELSE 'You' END AS written_by, m.body, m.created_at
				FROM ticket_messages m JOIN support_tickets t ON t.id = m.ticket_id
				WHERE t.user_id = ? AND NOT m.internal ORDER BY m.created_at""");
		SECTIONS.put("enquiries", """
				SELECT reference, first_name, last_name, email, phone, country, interest, message, consent_at,
				    privacy_notice_version, created_at
				FROM leads WHERE user_id = ? ORDER BY created_at""");
		SECTIONS.put("notifications", "SELECT title, body, created_at, read_at FROM notifications WHERE user_id = ? ORDER BY created_at");
		SECTIONS.put("signInSessions", """
				SELECT ip_address, user_agent, created_at, last_used_at, revoked_at FROM auth_sessions WHERE user_id = ? ORDER BY created_at""");
	}

	private final JdbcTemplate jdbc;
	private final AuditService audit;
	private final Clock clock;
	private final FixedWindowRateLimiter perUser;

	public PersonalDataExport(JdbcTemplate jdbc, AuditService audit, Clock clock) {
		this.jdbc = jdbc;
		this.audit = audit;
		this.clock = clock;
		this.perUser = new FixedWindowRateLimiter(5, Duration.ofHours(1), clock);
	}

	@Transactional
	public Map<String, Object> export(UUID userId) {
		perUser.acquire(userId.toString());
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("createdAt", clock.instant().toString());
		out.put("about", "The personal data SeaLease holds about you. Identity and bank numbers show only their last four "
				+ "digits. Why we hold it, how long, and who we share it with is in our privacy notice.");
		SECTIONS.forEach((name, sql) -> out.put(name, rows(sql, userId)));
		audit.record(AuditRecord.of(userId, AuditAction.PERSONAL_DATA_EXPORTED, "USER", userId));
		return out;
	}

	private List<Map<String, Object>> rows(String sql, UUID userId) {
		List<Map<String, Object>> rows = jdbc.queryForList(sql, userId);
		rows.forEach(row -> row.replaceAll((column, value) -> switch (value) {
			case null -> null;
			case Timestamp t -> t.toInstant().toString();
			case java.sql.Date d -> d.toLocalDate().toString();
			case java.math.BigDecimal n -> n.toPlainString();
			default -> value;
		}));
		return rows;
	}

}
