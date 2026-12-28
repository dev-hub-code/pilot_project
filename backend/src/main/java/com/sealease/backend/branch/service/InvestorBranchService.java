package com.sealease.backend.branch.service;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.branch.dto.BranchRef;
import com.sealease.backend.branch.dto.InvestorBranchPeriod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The branch each investor belongs to, now and before. Network investors always have one; online investors only once
 * Head Office gives them one, or when they were a branch's lead.
 */
@Service
public class InvestorBranchService {

	private final JdbcTemplate jdbc;
	private final BranchService branches;
	private final AuditService audit;
	private final Clock clock;

	public InvestorBranchService(JdbcTemplate jdbc, BranchService branches, AuditService audit, Clock clock) {
		this.jdbc = jdbc;
		this.branches = branches;
		this.audit = audit;
		this.clock = clock;
	}

	/** The branch of each of these people that has one, in one query. */
	@Transactional(readOnly = true)
	public Map<UUID, BranchRef> of(Collection<UUID> userIds) {
		Map<UUID, BranchRef> found = new HashMap<>();
		if (!userIds.isEmpty()) {
			jdbc.query("""
					SELECT i.user_id, b.id, b.name, b.active
					FROM investor_branches i JOIN branches b ON b.id = i.branch_id
					WHERE i.to_at IS NULL AND i.user_id = ANY (?)""", rs -> {
				found.put(rs.getObject("user_id", UUID.class),
						new BranchRef(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("active")));
			}, (Object) userIds.toArray(UUID[]::new));
		}
		return found;
	}

	/** Null when they have none. */
	@Transactional(readOnly = true)
	public BranchRef of(UUID userId) {
		return of(List.of(userId)).get(userId);
	}

	/** Newest first. */
	@Transactional(readOnly = true)
	public List<InvestorBranchPeriod> history(UUID userId) {
		return jdbc.query("""
				SELECT b.name, i.from_at, i.to_at, i.reason, trim(u.first_name || ' ' || u.last_name) AS assigned_by
				FROM investor_branches i JOIN branches b ON b.id = i.branch_id LEFT JOIN users u ON u.id = i.assigned_by
				WHERE i.user_id = ? ORDER BY i.from_at DESC, i.to_at DESC NULLS FIRST""",
				(rs, n) -> new InvestorBranchPeriod(rs.getString("name"), rs.getTimestamp("from_at").toInstant(),
						rs.getTimestamp("to_at") == null ? null : rs.getTimestamp("to_at").toInstant(),
						rs.getString("assigned_by"), rs.getString("reason")), userId);
	}

	/**
	 * Puts an investor at a branch, ending their time at the one before. The caller has checked the branch, and holds the
	 * account's lock if the account is not new.
	 *
	 * @param actorId  null when nobody chose it: they joined through an investor of that branch, or were its lead
	 * @param branchId null for Head Office
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void put(UUID actorId, UUID userId, UUID branchId, String reason) {
		UUID to = branchId == null ? branches.headOfficeId() : branchId;
		BranchRef before = of(userId);
		if (before != null && before.id().equals(to)) {
			return;
		}
		Timestamp now = Timestamp.from(Instant.now(clock));
		jdbc.update("UPDATE investor_branches SET to_at = greatest(from_at, ?) WHERE user_id = ? AND to_at IS NULL", now, userId);
		jdbc.update("INSERT INTO investor_branches (user_id, branch_id, from_at, assigned_by, reason) VALUES (?, ?, ?, ?, ?)",
				userId, to, now, actorId, reason);
		Map<String, Object> after = new HashMap<>(Map.of("branch", branches.names(List.of(to)).getFirst()));
		if (reason != null) {
			after.put("reason", reason);
		}
		AuditRecord record = AuditRecord.of(actorId == null ? userId : actorId, AuditAction.INVESTOR_BRANCH_CHANGED, "USER", userId)
			.withNewValue(after);
		audit.record(before == null ? record : record.withOldValue(Map.of("branch", before.name())));
	}

}
