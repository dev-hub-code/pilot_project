package com.sealease.backend.privacy.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.notification.service.NotificationService;
import com.sealease.backend.privacy.dto.AdminPrivacyRequest;
import com.sealease.backend.privacy.dto.Correction;
import com.sealease.backend.privacy.dto.CreatePrivacyRequest;
import com.sealease.backend.privacy.dto.Nominee;
import com.sealease.backend.privacy.dto.PrivacyOverview;
import com.sealease.backend.privacy.dto.PrivacyRequestResponse;
import com.sealease.backend.privacy.dto.PrivacyRequestStatus;
import com.sealease.backend.privacy.dto.PrivacyRequestType;
import com.sealease.backend.privacy.dto.RecordDeletionRequest;
import com.sealease.backend.privacy.dto.RequestChannel;
import com.sealease.backend.privacy.retention.AccountClosures;
import com.sealease.backend.privacy.retention.AccountDeletion;
import com.sealease.backend.user.dto.UserAccount;
import com.sealease.backend.user.service.UserProfileService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Requests people make about their personal data, and the person they name to act for them. Every request must be
 * answered within {@link #ANSWER_WITHIN}; staff with PRIVACY_REQUEST_MANAGE answer them, soonest due first.
 */
@Service
public class PrivacyRequestService {

	/** The longest the DPDP Rules, 2025 (rule 14) allow for answering. */
	public static final Duration ANSWER_WITHIN = Duration.ofDays(90);

	private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
	private static final String ENTITY = "PRIVACY_REQUEST";
	/** Where the person sees their requests. */
	private static final String PAGE = "/settings/privacy";

	private static final String ADMIN_SELECT = """
			SELECT r.*, u.email, u.first_name AS now_first, u.last_name AS now_last, p.date_of_birth AS now_dob,
			       p.nationality AS now_nationality, p.kyc_status,
			       nullif(trim(concat_ws(' ', s.first_name, s.last_name)), '') AS closer,
			       trim(concat_ws(' ', b.first_name, b.last_name)) AS recorder,
			       (SELECT count(*) FROM holdings h WHERE h.user_id = r.user_id AND h.status <> 'MATURED') AS running,
			       (SELECT count(*) FROM withdrawals w WHERE w.user_id = r.user_id
			           AND w.closed_at IS NULL) AS withdrawing,
			       EXISTS (SELECT 1 FROM ledger_accounts a JOIN ledger_account_totals t ON t.account_id = a.id
			           WHERE a.owner_user_id = r.user_id GROUP BY a.id
			           HAVING sum(CASE t.direction WHEN 'CREDIT' THEN t.total ELSE -t.total END) <> 0) AS has_money
			FROM privacy_requests r
			JOIN users u ON u.id = r.user_id
			LEFT JOIN user_profiles p ON p.user_id = r.user_id
			LEFT JOIN users s ON s.id = r.closed_by
			LEFT JOIN users b ON b.id = r.recorded_by
			""";

	private final JdbcTemplate jdbc;
	private final PrivacyService privacy;
	private final UserProfileService profiles;
	private final NotificationService notifications;
	private final AuditService audit;
	private final AccountClosures closures;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	public PrivacyRequestService(JdbcTemplate jdbc, PrivacyService privacy, UserProfileService profiles,
			NotificationService notifications, AuditService audit, AccountClosures closures,
			ApplicationEventPublisher events, Clock clock) {
		this.events = events;
		this.jdbc = jdbc;
		this.privacy = privacy;
		this.profiles = profiles;
		this.notifications = notifications;
		this.audit = audit;
		this.closures = closures;
		this.clock = clock;
	}

	// ----------------------------------------------------------------------------- the person's own

	@Transactional(readOnly = true)
	public PrivacyOverview overview(UUID userId) {
		return new PrivacyOverview(privacy.statusOf(userId), jdbc.query(
				"SELECT * FROM privacy_requests WHERE user_id = ? ORDER BY created_at DESC LIMIT 50",
				(rs, i) -> request(rs), userId), nomineeOf(userId).orElse(null));
	}

	@Transactional
	public PrivacyOverview create(UUID userId, CreatePrivacyRequest request) {
		Correction correction = request.correction();
		String details = request.details() == null || request.details().isBlank() ? null : request.details().strip();
		switch (request.type()) {
			case CONSENT_WITHDRAWAL -> throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Use \"Withdraw my consent\" instead");
			case CORRECTION -> {
				if (correction == null || correction.hasNothing()) {
					throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Enter the right value for at least one detail");
				}
			}
			case COMPLAINT -> {
				if (details == null) {
					throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Tell us what went wrong");
				}
			}
			case DELETION -> {
				// Nothing more is needed.
			}
		}
		insert(userId, request.type(), details, request.type() == PrivacyRequestType.CORRECTION ? correction : null);
		return overview(userId);
	}

	/** Takes back an open request. A withdrawn consent is given back by agreeing to the notice again instead. */
	@Transactional
	public PrivacyOverview cancel(UUID userId, UUID requestId) {
		int closed = jdbc.update("""
				UPDATE privacy_requests SET status = 'CANCELLED', closed_at = ?, first_name = NULL, last_name = NULL,
				    date_of_birth = NULL, nationality = NULL
				WHERE id = ? AND user_id = ? AND status = 'OPEN' AND request_type <> 'CONSENT_WITHDRAWAL'""",
				Timestamp.from(clock.instant()), requestId, userId);
		if (closed == 0) {
			throw new ResourceNotFoundException("Open request", requestId);
		}
		audit.record(AuditRecord.of(userId, AuditAction.PRIVACY_REQUEST_CANCELLED, ENTITY, requestId));
		return overview(userId);
	}

	/** Withdraws consent at once, and leaves staff a request to act on what follows from it. */
	@Transactional
	public PrivacyOverview withdrawConsent(UUID userId) {
		privacy.withdraw(userId);
		insert(userId, PrivacyRequestType.CONSENT_WITHDRAWAL, null, null);
		return overview(userId);
	}

	/** Agrees to the notice, again or for the first time; a withdrawal still waiting for staff is then settled. */
	@Transactional
	public void agree(UUID userId, Integer shownVersion) {
		privacy.agree(userId, shownVersion, ConsentSource.SIGNED_IN);
		jdbc.update("""
				UPDATE privacy_requests SET status = 'CANCELLED', closed_at = ?
				WHERE user_id = ? AND status = 'OPEN' AND request_type = 'CONSENT_WITHDRAWAL'""",
				Timestamp.from(clock.instant()), userId);
	}

	@Transactional
	public PrivacyOverview nominate(UUID userId, Nominee nominee) {
		jdbc.update("""
				INSERT INTO privacy_nominees (user_id, name, relationship, phone, email, updated_at) VALUES (?, ?, ?, ?, ?, ?)
				ON CONFLICT (user_id) DO UPDATE SET name = EXCLUDED.name, relationship = EXCLUDED.relationship,
				    phone = EXCLUDED.phone, email = EXCLUDED.email, updated_at = EXCLUDED.updated_at""",
				userId, nominee.name().strip(), nominee.relationship().strip(), nominee.phone(), nominee.email(),
				Timestamp.from(clock.instant()));
		audit.record(AuditRecord.of(userId, AuditAction.NOMINEE_CHANGED, "USER", userId).withNewValue(Map.of("nominee", "set")));
		return overview(userId);
	}

	@Transactional
	public PrivacyOverview removeNominee(UUID userId) {
		if (jdbc.update("DELETE FROM privacy_nominees WHERE user_id = ?", userId) > 0) {
			audit.record(AuditRecord.of(userId, AuditAction.NOMINEE_CHANGED, "USER", userId)
				.withNewValue(Map.of("nominee", "removed")));
		}
		return overview(userId);
	}

	// ----------------------------------------------------------------------------- staff

	/** Open requests, soonest due first; or the latest 100 closed ones. */
	@Transactional(readOnly = true)
	public List<AdminPrivacyRequest> list(boolean open) {
		return jdbc.query(ADMIN_SELECT + (open ? "WHERE r.status = 'OPEN' ORDER BY r.due_at, r.id"
				: "WHERE r.status <> 'OPEN' ORDER BY r.closed_at DESC, r.id LIMIT 100"), (rs, i) -> adminRequest(rs));
	}

	/**
	 * Records a deletion request that reached us by email, phone, letter or in person; it is then answered like any other.
	 * The time to answer runs from the day it reached us. The person is emailed, in case it was not them asking.
	 */
	@Transactional
	public AccountDeletion recordDeletion(UUID actorId, UUID userId, RecordDeletionRequest request) {
		if (actorId.equals(userId)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Someone else must record a request about your account");
		}
		UserAccount account = closures.requireDeletable(userId);
		Instant now = clock.instant();
		LocalDate today = LocalDate.ofInstant(now, ZONE);
		if (request.receivedOn().isAfter(today)) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The day they asked cannot be in the future");
		}
		Instant received = request.receivedOn().equals(today) ? now : request.receivedOn().atStartOfDay(ZONE).toInstant();
		Instant due = received.plus(ANSWER_WITHIN);
		UUID id = UUID.randomUUID();
		int added = jdbc.update("""
				INSERT INTO privacy_requests (id, user_id, request_type, status, created_at, due_at, recorded_by, channel, recorded_note)
				VALUES (?, ?, 'DELETION', 'OPEN', ?, ?, ?, ?, ?)
				ON CONFLICT (user_id, request_type) WHERE status = 'OPEN' DO NOTHING""", id, userId, Timestamp.from(received),
				Timestamp.from(due), actorId, request.channel().name(), request.identityCheck().strip());
		if (added == 0) {
			throw new BusinessException(ErrorCode.CONFLICT, "They already have an open deletion request");
		}
		audit.record(AuditRecord.of(actorId, AuditAction.PRIVACY_REQUEST_CREATED, ENTITY, id).withNewValue(Map.of("type",
				PrivacyRequestType.DELETION, "userId", userId.toString(), "channel", request.channel())));
		events.publishEvent(new RecordedRequestMail.Recorded(account.email(), account.firstName(), request.receivedOn(),
				LocalDate.ofInstant(due, ZONE)));
		return closures.deletion(userId);
	}

	/** Someone's nominee, for staff whom the nominee contacts: every look is audited. */
	@Transactional
	public Optional<Nominee> viewNominee(UUID actorId, UUID userId) {
		Optional<Nominee> nominee = nomineeOf(userId);
		nominee.ifPresent(n -> audit.record(AuditRecord.of(actorId, AuditAction.NOMINEE_VIEWED, "USER", userId)));
		return nominee;
	}

	/**
	 * Answers a request as done. A correction's values are put on the account; a deletion closes the account, whose data
	 * is then erased once its retention periods are over.
	 */
	@Transactional
	public void complete(UUID actorId, UUID requestId, String response) {
		Locked request = lockOpen(actorId, requestId);
		if (request.type() == PrivacyRequestType.DELETION) {
			closures.close(actorId, request.userId(), response.strip());
		}
		if (request.type() == PrivacyRequestType.CORRECTION) {
			profiles.correctFixedDetails(actorId, request.userId(), request.correction());
		}
		close(actorId, request, PrivacyRequestStatus.COMPLETED, response);
	}

	@Transactional
	public void decline(UUID actorId, UUID requestId, String response) {
		Locked request = lockOpen(actorId, requestId);
		if (request.type() == PrivacyRequestType.CONSENT_WITHDRAWAL) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"Withdrawing consent cannot be refused. Complete the request, and say what data the law makes us keep");
		}
		close(actorId, request, PrivacyRequestStatus.DECLINED, response);
	}

	private record Locked(UUID id, UUID userId, PrivacyRequestType type, Correction correction) {
	}

	private Locked lockOpen(UUID actorId, UUID requestId) {
		Locked request = jdbc.query("SELECT * FROM privacy_requests WHERE id = ? AND status = 'OPEN' FOR UPDATE",
				(rs, i) -> new Locked(requestId, rs.getObject("user_id", UUID.class),
						PrivacyRequestType.valueOf(rs.getString("request_type")), correction(rs)), requestId)
			.stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Open request", requestId));
		if (request.userId().equals(actorId)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Someone else must answer your own request");
		}
		return request;
	}

	private void close(UUID actorId, Locked request, PrivacyRequestStatus status, String response) {
		jdbc.update("""
				UPDATE privacy_requests SET status = ?, closed_at = ?, closed_by = ?, response = ?, first_name = NULL,
				    last_name = NULL, date_of_birth = NULL, nationality = NULL
				WHERE id = ?""", status.name(), Timestamp.from(clock.instant()), actorId, response.strip(), request.id());
		audit.record(AuditRecord.of(actorId, AuditAction.PRIVACY_REQUEST_CLOSED, ENTITY, request.id())
			.withNewValue(Map.of("type", request.type(), "status", status, "userId", request.userId().toString())));
		notifications.notify(request.userId(), "PRIVACY_REQUEST_ANSWERED", "We answered your privacy request", response.strip(), PAGE);
	}

	private void insert(UUID userId, PrivacyRequestType type, String details, Correction correction) {
		Instant now = clock.instant();
		UUID id = UUID.randomUUID();
		int added = jdbc.update("""
				INSERT INTO privacy_requests (id, user_id, request_type, status, details, first_name, last_name, date_of_birth,
				    nationality, created_at, due_at)
				VALUES (?, ?, ?, 'OPEN', ?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (user_id, request_type) WHERE status = 'OPEN' DO NOTHING""",
				id, userId, type.name(), details, correction == null ? null : correction.firstName(),
				correction == null ? null : correction.lastName(), correction == null ? null : correction.dateOfBirth(),
				correction == null ? null : correction.nationality(), Timestamp.from(now), Timestamp.from(now.plus(ANSWER_WITHIN)));
		if (added == 0) {
			throw new BusinessException(ErrorCode.CONFLICT, "You already have an open request of this kind");
		}
		audit.record(AuditRecord.of(userId, AuditAction.PRIVACY_REQUEST_CREATED, ENTITY, id).withNewValue(Map.of("type", type)));
	}

	private Optional<Nominee> nomineeOf(UUID userId) {
		return jdbc.query("SELECT name, relationship, phone, email FROM privacy_nominees WHERE user_id = ?",
				(rs, i) -> new Nominee(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), userId)
			.stream().findFirst();
	}

	private static Correction correction(ResultSet rs) throws SQLException {
		Correction c = new Correction(rs.getString("first_name"), rs.getString("last_name"),
				rs.getObject("date_of_birth", LocalDate.class), rs.getString("nationality"));
		return c.hasNothing() ? null : c;
	}

	private static PrivacyRequestResponse request(ResultSet rs) throws SQLException {
		Timestamp closed = rs.getTimestamp("closed_at");
		return new PrivacyRequestResponse(rs.getObject("id", UUID.class), PrivacyRequestType.valueOf(rs.getString("request_type")),
				PrivacyRequestStatus.valueOf(rs.getString("status")), rs.getString("details"), correction(rs),
				rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("due_at").toInstant(),
				closed == null ? null : closed.toInstant(), rs.getString("response"),
				rs.getString("channel") == null ? null : RequestChannel.valueOf(rs.getString("channel")));
	}

	private static AdminPrivacyRequest adminRequest(ResultSet rs) throws SQLException {
		return new AdminPrivacyRequest(request(rs), rs.getObject("user_id", UUID.class), rs.getString("email"),
				new AdminPrivacyRequest.Current(rs.getString("now_first"), rs.getString("now_last"),
						rs.getObject("now_dob", LocalDate.class), rs.getString("now_nationality"), rs.getString("kyc_status")),
				new AdminPrivacyRequest.Ties(rs.getLong("running"), rs.getLong("withdrawing"), rs.getBoolean("has_money")),
				rs.getString("closer"), rs.getString("channel") == null ? null
						: new AdminPrivacyRequest.Recorded(rs.getString("recorder"), rs.getString("recorded_note")));
	}

}
