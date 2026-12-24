package com.sealease.backend.branch.controller;

import com.sealease.backend.branch.dto.BranchRef;
import com.sealease.backend.branch.dto.BranchRequest;
import com.sealease.backend.branch.dto.BranchResponse;
import com.sealease.backend.branch.dto.MyBranches;
import com.sealease.backend.branch.dto.StaffBranchesRequest;
import com.sealease.backend.branch.dto.StaffManagerRequest;
import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.branch.service.BranchService;
import com.sealease.backend.branch.service.StaffBranchService;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The company's branches, and the staff who work at them. */
@RestController
public class AdminBranchController {

	private final BranchService branches;
	private final StaffBranchService staffBranches;
	private final BranchAccess access;

	public AdminBranchController(BranchService branches, StaffBranchService staffBranches, BranchAccess access) {
		this.access = access;
		this.branches = branches;
		this.staffBranches = staffBranches;
	}

	/**
	 * Open to every employee: any of them may invite an investor, and chooses the branch when doing so. Branch employees
	 * see only their own.
	 */
	@GetMapping("/api/v1/admin/branches")
	@PreAuthorize("isAuthenticated() and !hasAuthority('INVESTOR_PORTAL')")
	public List<BranchResponse> list(AuthenticatedUser viewer) {
		return branches.list(access.limitOf(viewer));
	}

	/** Where the signed-in employee works. */
	@GetMapping("/api/v1/admin/branches/mine")
	@PreAuthorize("isAuthenticated() and !hasAuthority('INVESTOR_PORTAL')")
	public MyBranches mine(AuthenticatedUser viewer) {
		Set<UUID> limit = access.limitOf(viewer);
		return new MyBranches(limit == null, limit == null ? List.of() : branches.list(limit).stream()
			.map(b -> new BranchRef(b.id(), b.name(), b.active())).toList());
	}

	@PostMapping("/api/v1/admin/branches")
	@PreAuthorize("hasAuthority('BRANCH_MANAGE')")
	@ResponseStatus(HttpStatus.CREATED)
	public BranchResponse create(AuthenticatedUser actor, @Valid @RequestBody BranchRequest request) {
		return branches.create(actor.userId(), request);
	}

	@PutMapping("/api/v1/admin/branches/{branchId}")
	@PreAuthorize("hasAuthority('BRANCH_MANAGE')")
	public BranchResponse update(AuthenticatedUser actor, @PathVariable UUID branchId, @Valid @RequestBody BranchRequest request) {
		return branches.update(actor.userId(), branchId, request);
	}

	@PostMapping("/api/v1/admin/branches/{branchId}/activate")
	@PreAuthorize("hasAuthority('BRANCH_MANAGE')")
	public BranchResponse activate(AuthenticatedUser actor, @PathVariable UUID branchId) {
		return branches.setActive(actor.userId(), branchId, true);
	}

	@PostMapping("/api/v1/admin/branches/{branchId}/deactivate")
	@PreAuthorize("hasAuthority('BRANCH_MANAGE')")
	public BranchResponse deactivate(AuthenticatedUser actor, @PathVariable UUID branchId) {
		return branches.setActive(actor.userId(), branchId, false);
	}

	/** Sets the branches an employee works at: one or several. */
	@PutMapping("/api/v1/admin/staff/{userId}/branches")
	@PreAuthorize("hasAuthority('USER_ROLE_ASSIGN')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void assignStaff(AuthenticatedUser actor, @PathVariable UUID userId, @Valid @RequestBody StaffBranchesRequest request) {
		staffBranches.replace(actor.userId(), userId, request.branches());
	}

	/** Sets who an employee reports to. */
	@PutMapping("/api/v1/admin/staff/{userId}/manager")
	@PreAuthorize("hasAuthority('USER_ROLE_ASSIGN')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void setManager(AuthenticatedUser actor, @PathVariable UUID userId, @RequestBody StaffManagerRequest request) {
		staffBranches.setManager(actor.userId(), userId, request.managerId());
	}

}
