package com.sealease.backend.branch.service;

import com.sealease.backend.branch.entity.InvestorBranch;
import com.sealease.backend.branch.entity.StaffBranch;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The one place that decides which branches' people and records an employee may see. Holders of a branch role see the
 * branches they are assigned to and nothing else - with no branch, nothing at all. Everyone else works at Head Office
 * and sees every branch. Read from the database each time, so moving someone takes effect at once.
 *
 * <p>Branch roles may only hold {@code PermissionCode.isAllowedAtBranch} permissions; every endpoint those open must use
 * this class ({@code BranchAccessIntegrationTest} lists them).
 */
@Service
public class BranchAccess {

	/** Records that belong to an investor. */
	public enum InvestorRecord {
		ORDER("Order", "SELECT user_id FROM orders WHERE id = ?"),
		HOLDING("Holding", "SELECT user_id FROM holdings WHERE id = ?"),
		WITHDRAWAL("Withdrawal", "SELECT user_id FROM withdrawals WHERE id = ?");

		private final String label;
		private final String owner;

		InvestorRecord(String label, String owner) {
			this.label = label;
			this.owner = owner;
		}
	}

	private final JdbcTemplate jdbc;

	public BranchAccess(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** The branches the viewer is limited to - possibly none; null when they see every branch. */
	@Transactional(readOnly = true)
	public Set<UUID> limitOf(AuthenticatedUser viewer) {
		return limitOf(viewer.userId());
	}

	/** The branches an employee is limited to - possibly none; null when they see every branch. */
	@Transactional(readOnly = true)
	public Set<UUID> limitOf(UUID staffId) {
		boolean atBranch = Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
				               WHERE ur.user_id = ? AND r.branch_role)""", Boolean.class, staffId));
		return atBranch ? Set.copyOf(jdbc.queryForList("SELECT branch_id FROM staff_branches WHERE user_id = ?", UUID.class,
				staffId)) : null;
	}

	/** The viewer's limit, narrowed to one chosen branch when given. */
	@Transactional(readOnly = true)
	public Set<UUID> limitOf(AuthenticatedUser viewer, UUID branchId) {
		Set<UUID> limit = limitOf(viewer);
		if (branchId == null) {
			return limit;
		}
		return limit == null || limit.contains(branchId) ? Set.of(branchId) : Set.of();
	}

	/** The branch for someone the viewer adds: a branch employee may choose only their own. Null means Head Office. */
	@Transactional(readOnly = true)
	public UUID branchForNewInvestor(AuthenticatedUser viewer, UUID chosen) {
		return branchForNew(limitOf(viewer), chosen);
	}

	/** The same for someone already known to be limited to these branches; null for Head Office. */
	public UUID branchForNew(Set<UUID> limit, UUID chosen) {
		if (limit == null) {
			return chosen;
		}
		if (chosen == null && limit.size() == 1) {
			return limit.iterator().next();
		}
		if (chosen == null || !limit.contains(chosen)) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose one of your branches");
		}
		return chosen;
	}

	/** An investor of another branch is not found, as if they did not exist. */
	@Transactional(readOnly = true)
	public void requireInvestor(AuthenticatedUser viewer, UUID investorId) {
		Set<UUID> limit = limitOf(viewer);
		if (limit != null && !investorAt(investorId, limit)) {
			throw new ResourceNotFoundException("User", investorId);
		}
	}

	/** A record of another branch's investor is not found, as if it did not exist. */
	@Transactional(readOnly = true)
	public void requireRecord(AuthenticatedUser viewer, InvestorRecord type, UUID recordId) {
		Set<UUID> limit = limitOf(viewer);
		if (limit == null) {
			return;
		}
		List<UUID> owner = jdbc.queryForList(type.owner, UUID.class, recordId);
		if (owner.isEmpty() || !investorAt(owner.getFirst(), limit)) {
			throw new ResourceNotFoundException(type.label, recordId);
		}
	}

	/** An employee who works at none of the viewer's branches is not found. */
	@Transactional(readOnly = true)
	public void requireColleague(AuthenticatedUser viewer, UUID staffId) {
		Set<UUID> limit = limitOf(viewer);
		if (limit != null && !exists("SELECT EXISTS (SELECT 1 FROM staff_branches WHERE user_id = ? AND branch_id = ANY (?))",
				staffId, limit)) {
			throw new ResourceNotFoundException("Staff member", staffId);
		}
	}

	/** For work that covers every branch at once, such as bank payment batches. */
	@Transactional(readOnly = true)
	public void requireHeadOffice(AuthenticatedUser viewer) {
		if (limitOf(viewer) != null) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "Only Head Office can see this");
		}
	}

	/** The person belongs to one of the branches now, as an investor or as an employee. */
	public static Predicate belongsTo(Expression<UUID> userId, Set<UUID> branches, CriteriaQuery<?> query, CriteriaBuilder cb) {
		if (branches.isEmpty()) {
			return cb.disjunction();
		}
		Subquery<UUID> staff = query.subquery(UUID.class);
		Root<StaffBranch> works = staff.from(StaffBranch.class);
		staff.select(works.get("userId")).where(works.get("branchId").in(branches));
		return cb.or(investorAt(userId, branches, query, cb), userId.in(staff));
	}

	/** The investor belongs to one of the branches now. */
	public static Predicate investorAt(Expression<UUID> investorId, Set<UUID> branches, CriteriaQuery<?> query,
			CriteriaBuilder cb) {
		if (branches.isEmpty()) {
			return cb.disjunction();
		}
		Subquery<UUID> investors = query.subquery(UUID.class);
		Root<InvestorBranch> at = investors.from(InvestorBranch.class);
		investors.select(at.get("userId")).where(cb.isNull(at.get("toAt")), at.get("branchId").in(branches));
		return investorId.in(investors);
	}

	private boolean investorAt(UUID investorId, Set<UUID> branches) {
		return exists("""
				SELECT EXISTS (SELECT 1 FROM investor_branches
				               WHERE user_id = ? AND to_at IS NULL AND branch_id = ANY (?))""", investorId, branches);
	}

	private boolean exists(String sql, UUID userId, Set<UUID> branches) {
		return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, userId, branches.toArray(UUID[]::new)));
	}

}
