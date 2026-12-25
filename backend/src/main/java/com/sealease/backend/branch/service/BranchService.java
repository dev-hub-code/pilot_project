package com.sealease.backend.branch.service;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.branch.dto.BranchRequest;
import com.sealease.backend.branch.dto.BranchResponse;
import com.sealease.backend.branch.entity.Branch;
import com.sealease.backend.branch.repository.BranchRepository;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The company's branches, maintained by administrators. */
@Service
public class BranchService {

	private static final String ENTITY = "BRANCH";

	private final BranchRepository branches;
	private final JdbcTemplate jdbc;
	private final AuditService audit;

	public BranchService(BranchRepository branches, JdbcTemplate jdbc, AuditService audit) {
		this.branches = branches;
		this.jdbc = jdbc;
		this.audit = audit;
	}

	/** Head Office, then the other branches, active ones first; only those in {@code limit} unless it is null. */
	@Transactional(readOnly = true)
	public List<BranchResponse> list(Set<UUID> limit) {
		return list().stream().filter(b -> limit == null || limit.contains(b.id())).toList();
	}

	private List<BranchResponse> list() {
		Map<UUID, Long> staff = countBy("SELECT branch_id, count(*) AS people FROM staff_branches GROUP BY branch_id");
		Map<UUID, Long> investors = countBy("""
				SELECT branch_id, count(*) AS people FROM investor_branches WHERE to_at IS NULL GROUP BY branch_id""");
		return branches.findAllByOrderByHeadOfficeDescActiveDescNameAsc().stream()
			.map(b -> BranchResponse.from(b, staff.getOrDefault(b.getId(), 0L), investors.getOrDefault(b.getId(), 0L)))
			.toList();
	}

	@Transactional
	public BranchResponse create(UUID actorId, BranchRequest request) {
		if (branches.existsByNameIgnoreCase(request.name().strip())) {
			throw duplicate("name");
		}
		if (branches.existsByCode(request.code())) {
			throw duplicate("code");
		}
		Branch branch = branches.saveAndFlush(new Branch(actorId, request));
		audit.record(AuditRecord.of(actorId, AuditAction.BRANCH_CREATED, ENTITY, branch.getId()).withNewValue(snapshot(branch)));
		return view(branch);
	}

	@Transactional
	public BranchResponse update(UUID actorId, UUID branchId, BranchRequest request) {
		Branch branch = load(branchId);
		if (branches.existsByNameIgnoreCaseAndIdNot(request.name().strip(), branchId)) {
			throw duplicate("name");
		}
		if (branches.existsByCodeAndIdNot(request.code(), branchId)) {
			throw duplicate("code");
		}
		Map<String, Object> before = snapshot(branch);
		branch.update(request);
		branches.flush();
		audit.record(AuditRecord.of(actorId, AuditAction.BRANCH_UPDATED, ENTITY, branchId)
			.withOldValue(before).withNewValue(snapshot(branch)));
		return view(branch);
	}

	/** Nobody new is put at an inactive branch; the people already there stay until they are moved. */
	@Transactional
	public BranchResponse setActive(UUID actorId, UUID branchId, boolean active) {
		Branch branch = load(branchId);
		if (branch.isHeadOffice() && !active) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Head Office cannot be deactivated");
		}
		if (!active && Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT coalesce((SELECT balance_after FROM branch_cash_entries WHERE branch_id = ? ORDER BY seq DESC LIMIT 1), 0) > 0
				    OR EXISTS (SELECT 1 FROM cash_movements WHERE closed_at IS NULL AND ? IN (from_branch_id, to_branch_id))""",
				Boolean.class, branchId, branchId))) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"This branch still has cash, or cash movements that are not finished");
		}
		if (!active && holds(InvestorCashBranches.TO_MOVE, branchId)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"Investors' cash still waits at this branch: move it to another branch on the cash desk first");
		}
		if (!active && holds(InvestorCashBranches.UNDECIDED, branchId)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"Cash this branch took is not confirmed yet, or still has to be handed back: finish that first");
		}
		if (branch.isActive() != active) {
			branch.setActive(active);
			branches.flush();
			audit.record(AuditRecord.of(actorId, active ? AuditAction.BRANCH_ACTIVATED : AuditAction.BRANCH_DEACTIVATED,
					ENTITY, branchId));
		}
		return view(branch);
	}

	private boolean holds(String condition, UUID branchId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("SELECT " + condition + " FROM branches b WHERE b.id = ?", Boolean.class,
				branchId));
	}

	/** Where investors belong until they are put elsewhere. */
	@Transactional(readOnly = true)
	public UUID headOfficeId() {
		return branches.findByHeadOfficeTrue().orElseThrow(() -> new IllegalStateException("There is no Head Office branch")).getId();
	}

	/** A branch someone may newly be put at. */
	@Transactional(readOnly = true)
	public void requireActive(UUID branchId) {
		if (branches.findById(branchId).filter(Branch::isActive).isEmpty()) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "That branch is not available; choose another");
		}
	}

	@Transactional(readOnly = true)
	public List<String> names(Collection<UUID> ids) {
		return branches.findAllById(ids).stream().map(Branch::getName).sorted().toList();
	}

	private BranchResponse view(Branch branch) {
		return list().stream().filter(b -> b.id().equals(branch.getId())).findFirst().orElseThrow();
	}

	private Map<UUID, Long> countBy(String sql) {
		Map<UUID, Long> counts = new HashMap<>();
		jdbc.query(sql, rs -> {
			counts.put(rs.getObject("branch_id", UUID.class), rs.getLong("people"));
		});
		return counts;
	}

	private Branch load(UUID branchId) {
		return branches.findById(branchId).orElseThrow(() -> new ResourceNotFoundException("Branch", branchId));
	}

	private static BusinessException duplicate(String what) {
		return new BusinessException(ErrorCode.CONFLICT, "There is already a branch with this " + what);
	}

	private static Map<String, Object> snapshot(Branch b) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("code", b.getCode());
		values.put("name", b.getName());
		values.put("address", b.getAddress());
		values.put("city", b.getCity());
		values.put("district", b.getDistrict());
		values.put("state", b.getState());
		values.put("contactPhone", b.getContactPhone());
		values.put("openedOn", b.getOpenedOn() == null ? null : b.getOpenedOn().toString());
		values.values().removeIf(java.util.Objects::isNull);
		return values;
	}

}
