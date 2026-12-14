package com.sealease.backend.terms.service;

import com.sealease.backend.common.cache.Caches;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.terms.dto.TermsRequest;
import com.sealease.backend.terms.dto.TermsView;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The website's terms and conditions, which super administrators maintain (TERMS_MANAGE). Each save is a new version,
 * in force from then on; every account records the version it accepted when it signed up.
 */
@Service
public class TermsService {

	private static final String ENTITY = "TERMS";

	private final JdbcTemplate jdbc;
	private final WordingVersions versions;
	private final AuditService audit;
	private final Clock clock;

	public TermsService(JdbcTemplate jdbc, AuditService audit, Clock clock) {
		this.jdbc = jdbc;
		this.versions = new WordingVersions(jdbc, "terms_versions");
		this.audit = audit;
		this.clock = clock;
	}

	/**
	 * The version in force, as shown. Cached briefly; a save clears it. {@link #accept} reads it fresh, so an account
	 * always records the version actually in force.
	 */
	@Cacheable(cacheNames = Caches.Names.TERMS, key = "'current'")
	@Transactional(readOnly = true)
	public TermsView.Version current() {
		return versions.current()
			.orElseThrow(() -> new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"No terms and conditions have been written yet"));
	}

	@Transactional(readOnly = true)
	public TermsView view() {
		List<TermsView.Version> history = versions.history();
		TermsView.Version current = history.isEmpty() ? null : history.getFirst();
		Long accepted = current == null ? 0L
				: jdbc.queryForObject("SELECT count(*) FROM users WHERE terms_version = ?", Long.class, current.version());
		return new TermsView(current, accepted == null ? 0 : accepted, history);
	}

	/** Saves new wording as the next version, in force from now on. */
	@Transactional
	@CacheEvict(cacheNames = Caches.Names.TERMS, allEntries = true)
	public TermsView.Version save(UUID actorId, TermsRequest request) {
		TermsView.Version saved = versions.save(actorId, request, clock.instant());
		audit.record(AuditRecord.of(actorId, AuditAction.TERMS_UPDATED, ENTITY, saved.id())
			.withNewValue(Map.of("version", saved.version(), "title", saved.title())));
		return saved;
	}

	/** Records that the account accepted the version in force now. */
	@Transactional
	public void accept(UUID userId) {
		jdbc.update("UPDATE users SET terms_version = ?, terms_accepted_at = ? WHERE id = ?", current().version(),
				Timestamp.from(clock.instant()), userId);
	}

}
