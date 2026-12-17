package com.sealease.backend.privacy.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.privacy.dto.PrivacyConsentStatus;
import com.sealease.backend.terms.dto.TermsRequest;
import com.sealease.backend.terms.dto.TermsView;
import com.sealease.backend.terms.service.WordingVersions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The privacy notice (DPDP Act, 2023) and people's agreement to it, separate from the terms and conditions. Nothing is
 * asked until the first version is published. Agreement is always to the exact version the person was shown.
 */
@Service
public class PrivacyService {

	/** Marks a blank in the draft notice that still has to be filled in; wording with one cannot be published. */
	static final String BLANK = "[TO CONFIRM";

	private static final String ENTITY = "PRIVACY_NOTICE";

	private final JdbcTemplate jdbc;
	private final WordingVersions versions;
	private final AuditService audit;
	private final Clock clock;

	public PrivacyService(JdbcTemplate jdbc, AuditService audit, Clock clock) {
		this.jdbc = jdbc;
		this.versions = new WordingVersions(jdbc, "privacy_notice_versions");
		this.audit = audit;
		this.clock = clock;
	}

	/** The notice in force; empty until the first is published. */
	@Transactional(readOnly = true)
	public Optional<TermsView.Version> current() {
		return versions.current();
	}

	@Transactional(readOnly = true)
	public TermsView view() {
		List<TermsView.Version> history = versions.history();
		TermsView.Version current = history.isEmpty() ? null : history.getFirst();
		Long agreed = current == null ? 0L
				: jdbc.queryForObject("SELECT count(*) FROM privacy_consents WHERE notice_version = ?", Long.class, current.version());
		return new TermsView(current, agreed == null ? 0 : agreed, history);
	}

	/** Publishes the wording as the next version: everyone is asked to agree to it from now on. */
	@Transactional
	public TermsView.Version publish(UUID actorId, TermsRequest request) {
		if (request.title().contains(BLANK) || request.body().contains(BLANK)) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED,
					"Fill in every \"" + BLANK + " …]\" before publishing the privacy notice");
		}
		TermsView.Version saved = versions.save(actorId, request, clock.instant());
		audit.record(AuditRecord.of(actorId, AuditAction.PRIVACY_NOTICE_UPDATED, ENTITY, saved.id())
			.withNewValue(Map.of("version", saved.version(), "title", saved.title())));
		return saved;
	}

	/**
	 * Checks that a person agreed to the notice in force.
	 *
	 * @param shown the version they were shown and agreed to; {@code null} if they agreed to none
	 * @return the version in force; {@code null} when no notice is published, and nothing has to be agreed to
	 */
	@Transactional(readOnly = true)
	public Integer requireAgreement(Integer shown) {
		Integer inForce = currentVersion();
		if (inForce == null) {
			return null;
		}
		if (shown == null) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Read and agree to the privacy notice to continue");
		}
		if (!inForce.equals(shown)) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED,
					"The privacy notice has changed. Reload this page, read the new notice and agree to it");
		}
		return inForce;
	}

	/** Records that the account agreed to the notice in force, after checking it is the one they were shown. */
	@Transactional
	public void agree(UUID userId, Integer shown, ConsentSource source) {
		Integer version = requireAgreement(shown);
		if (version == null) {
			return;
		}
		int added = jdbc.update("""
				INSERT INTO privacy_consents (id, user_id, notice_version, source, agreed_at) VALUES (?, ?, ?, ?, ?)
				ON CONFLICT (user_id, notice_version) DO UPDATE
				SET source = EXCLUDED.source, agreed_at = EXCLUDED.agreed_at, withdrawn_at = NULL
				WHERE privacy_consents.withdrawn_at IS NOT NULL""",
				UUID.randomUUID(), userId, version, source.name(), Timestamp.from(clock.instant()));
		if (added > 0) {
			audit.record(AuditRecord.of(userId, AuditAction.PRIVACY_CONSENT_GIVEN, "USER", userId)
				.withNewValue(Map.of("version", version, "source", source.name())));
		}
	}

	@Transactional(readOnly = true)
	public PrivacyConsentStatus statusOf(UUID userId) {
		Integer version = currentVersion();
		if (version == null) {
			return new PrivacyConsentStatus(null, true, null, null);
		}
		// The latest agreement decides: withdrawing it also covers notices published since.
		return jdbc.query("""
				SELECT notice_version, agreed_at, withdrawn_at FROM privacy_consents WHERE user_id = ?
				ORDER BY notice_version DESC LIMIT 1""", (rs, i) -> {
			Timestamp withdrawn = rs.getTimestamp("withdrawn_at");
			boolean agreed = withdrawn == null && rs.getInt("notice_version") == version;
			return new PrivacyConsentStatus(version, agreed, agreed ? rs.getTimestamp("agreed_at").toInstant() : null,
					withdrawn == null ? null : withdrawn.toInstant());
		}, userId).stream().findFirst().orElseGet(() -> new PrivacyConsentStatus(version, false, null, null));
	}

	/** Withdraws consent. It stops new investments at once; agreements already made carry on. */
	@Transactional
	public void withdraw(UUID userId) {
		int withdrawn = jdbc.update("""
				UPDATE privacy_consents SET withdrawn_at = ? WHERE user_id = ? AND withdrawn_at IS NULL""",
				Timestamp.from(clock.instant()), userId);
		if (withdrawn == 0) {
			throw new BusinessException(ErrorCode.CONFLICT, "You have no consent to withdraw");
		}
		audit.record(AuditRecord.of(userId, AuditAction.PRIVACY_CONSENT_WITHDRAWN, "USER", userId));
	}

	private Integer currentVersion() {
		return jdbc.queryForObject("SELECT max(version) FROM privacy_notice_versions", Integer.class);
	}

}
