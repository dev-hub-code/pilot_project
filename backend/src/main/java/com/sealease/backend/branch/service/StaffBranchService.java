package com.sealease.backend.branch.service;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.role.event.UserAuthoritiesChangedEvent;
import com.sealease.backend.role.service.UserRoleService;
import com.sealease.backend.user.service.UserAccountService;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Where employees work and who they report to. Holders of a branch role work at one or several branches; everyone else is
 * at Head Office, which has no assignment.
 */
@Service
public class StaffBranchService {

	private final JdbcTemplate jdbc;
	private final BranchService branches;
	private final UserRoleService userRoles;
	private final UserAccountService accounts;
	private final AuditService audit;
	private final Clock clock;

	public StaffBranchService(JdbcTemplate jdbc, BranchService branches, UserRoleService userRoles,
			UserAccountService accounts, AuditService audit, Clock clock) {
		this.jdbc = jdbc;
		this.branches = branches;
		this.userRoles = userRoles;
		this.accounts = accounts;
		this.audit = audit;
		this.clock = clock;
	}

	/** Replaces the employee's branches: at least one for a branch role, none for Head Office. */
	@Transactional
	public void replace(UUID actorId, UUID userId, Set<UUID> requested) {
		accounts.getAccount(userId);
		if (actorId.equals(userId) && !userRoles.holds(actorId, PermissionCode.SYSTEM_SETTINGS_MANAGE)) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot change your own branches");
		}
		if (userRoles.authoritiesOf(userId).permissions().stream().noneMatch(PermissionCode::isAdministrative)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Only employees are assigned branches");
		}
		userRoles.requireActorCovers(actorId, userId);
		// One change at a time per employee.
		jdbc.queryForList("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userId);
		Set<UUID> current = new HashSet<>(
				jdbc.queryForList("SELECT branch_id FROM staff_branches WHERE user_id = ?", UUID.class, userId));
		if (hasBranchRole(userId) && requested.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose at least one branch for the employee");
		}
		if (!hasBranchRole(userId) && !requested.isEmpty()) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"Head Office employees see every branch; only branch roles are assigned to one");
		}
		Set<UUID> added = new HashSet<>(requested);
		added.removeAll(current);
		// An inactive branch may stay on an employee who already has it, but is not newly given.
		added.forEach(branches::requireActive);
		Set<UUID> removed = new HashSet<>(current);
		removed.removeAll(requested);
		if (added.isEmpty() && removed.isEmpty()) {
			return;
		}
		List<String> before = branches.names(current);
		removed.forEach(id -> jdbc.update("DELETE FROM staff_branches WHERE user_id = ? AND branch_id = ?", userId, id));
		Timestamp now = Timestamp.from(clock.instant());
		added.forEach(id -> jdbc.update(
				"INSERT INTO staff_branches (user_id, branch_id, assigned_by, assigned_at) VALUES (?, ?, ?, ?)",
				userId, id, actorId, now));
		audit.record(AuditRecord.of(actorId, AuditAction.STAFF_BRANCHES_CHANGED, "USER", userId)
			.withOldValue(Map.of("branches", before))
			.withNewValue(Map.of("branches", branches.names(requested))));
	}

	/** Sets who the employee reports to; null for nobody. */
	@Transactional
	public void setManager(UUID actorId, UUID userId, UUID managerId) {
		accounts.getAccount(userId);
		if (userId.equals(managerId)) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "An employee cannot report to themselves");
		}
		requireEmployee(userId);
		userRoles.requireActorCovers(actorId, userId);
		if (managerId != null) {
			accounts.getAccount(managerId);
			requireEmployee(managerId);
		}
		UUID before = jdbc.queryForList("SELECT manager_id FROM staff_managers WHERE user_id = ?", UUID.class, userId).stream()
			.findFirst().orElse(null);
		if (Objects.equals(before, managerId)) {
			return;
		}
		if (managerId == null) {
			jdbc.update("DELETE FROM staff_managers WHERE user_id = ?", userId);
		}
		else {
			jdbc.update("""
					INSERT INTO staff_managers (user_id, manager_id, assigned_by, assigned_at) VALUES (?, ?, ?, ?)
					ON CONFLICT (user_id) DO UPDATE SET manager_id = excluded.manager_id, assigned_by = excluded.assigned_by,
					    assigned_at = excluded.assigned_at""", userId, managerId, actorId, Timestamp.from(clock.instant()));
		}
		audit.record(AuditRecord.of(actorId, AuditAction.STAFF_MANAGER_CHANGED, "USER", userId)
			.withOldValue(Map.of("managerId", String.valueOf(before)))
			.withNewValue(Map.of("managerId", String.valueOf(managerId))));
	}

	/** Someone who no longer holds a branch role leaves their branches: getting one again needs a new assignment. */
	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void onAuthoritiesChanged(UserAuthoritiesChangedEvent event) {
		for (UUID userId : event.userIds()) {
			if (!hasBranchRole(userId)) {
				jdbc.update("DELETE FROM staff_branches WHERE user_id = ?", userId);
			}
		}
	}

	private void requireEmployee(UUID userId) {
		if (userRoles.authoritiesOf(userId).permissions().stream().noneMatch(PermissionCode::isAdministrative)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Only employees report to, or manage, someone");
		}
	}

	private boolean hasBranchRole(UUID userId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
				               WHERE ur.user_id = ? AND r.branch_role)""", Boolean.class, userId));
	}

}
