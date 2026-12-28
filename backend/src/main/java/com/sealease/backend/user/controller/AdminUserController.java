package com.sealease.backend.user.controller;

import com.sealease.backend.branch.dto.InvestorBranchPeriod;
import com.sealease.backend.branch.dto.InvestorBranchRequest;
import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.branch.service.InvestorBranchService;
import com.sealease.backend.common.api.PageResponse;
import com.sealease.backend.common.api.ReasonRequest;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.security.AuthenticatedUser;
import com.sealease.backend.user.dto.AdminUserDetail;
import com.sealease.backend.user.dto.AdminUserSummary;
import com.sealease.backend.user.dto.ChangeInvestorTypeRequest;
import com.sealease.backend.user.dto.UserKind;
import com.sealease.backend.user.dto.UserSearchCriteria;
import com.sealease.backend.user.entity.KycStatus;
import com.sealease.backend.user.entity.UserStatus;
import com.sealease.backend.user.service.UserAdministrationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/users")
public class AdminUserController {

	private final UserAdministrationService administration;
	private final InvestorBranchService investorBranches;
	private final BranchAccess access;

	public AdminUserController(UserAdministrationService administration, InvestorBranchService investorBranches,
			BranchAccess access) {
		this.investorBranches = investorBranches;
		this.access = access;
		this.administration = administration;
	}

	@GetMapping
	@PreAuthorize("hasAuthority('USER_VIEW')")
	public PageResponse<AdminUserSummary> search(
			@RequestParam(required = false) @Size(max = 100) String q,
			@RequestParam(required = false) UserStatus status,
			@RequestParam(required = false) KycStatus kycStatus,
			@RequestParam(required = false) Boolean emailVerified,
			@RequestParam(required = false) UserKind kind,
			@RequestParam(required = false) UUID branchId,
			@PageableDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
			AuthenticatedUser viewer) {
		return PageResponse.from(administration.search(new UserSearchCriteria(q, status, kycStatus, emailVerified, kind,
				investorsOnly(viewer), access.limitOf(viewer, branchId)), pageable));
	}

	/** A viewer who may not see employees gets 404 for a staff account, as if it did not exist. */
	@GetMapping("/{userId}")
	@PreAuthorize("hasAuthority('USER_VIEW')")
	public AdminUserDetail detail(AuthenticatedUser viewer, @PathVariable UUID userId) {
		access.requireInvestor(viewer, userId);
		return forViewer(viewer, administration.view(viewer.userId(), userId, investorsOnly(viewer)));
	}

	/** Only admins see the full mobile number. */
	private static AdminUserDetail forViewer(AuthenticatedUser viewer, AdminUserDetail detail) {
		return viewer.hasPermission(PermissionCode.PHONE_NUMBER_VIEW.name()) ? detail : detail.withMaskedPhone();
	}

	/** Branch employees see their colleagues only in the staff list. */
	private boolean investorsOnly(AuthenticatedUser viewer) {
		return !viewer.hasPermission(PermissionCode.STAFF_ACCOUNT_VIEW.name()) || access.limitOf(viewer) != null;
	}

	@PostMapping("/{userId}/suspend")
	@PreAuthorize("hasAuthority('USER_SUSPEND')")
	public AdminUserDetail suspend(AuthenticatedUser actor, @PathVariable UUID userId,
			@Valid @RequestBody ReasonRequest request) {
		return forViewer(actor, administration.suspend(actor.userId(), userId, request.reason()));
	}

	@PostMapping("/{userId}/reactivate")
	@PreAuthorize("hasAuthority('USER_SUSPEND')")
	public AdminUserDetail reactivate(AuthenticatedUser actor, @PathVariable UUID userId,
			@Valid @RequestBody ReasonRequest request) {
		return forViewer(actor, administration.reactivate(actor.userId(), userId, request.reason()));
	}

	/**
	 * Switches an investor between online and network, or changes whether a network investor's signups join the
	 * network. Refused while they have an order awaiting payment or a withdrawal in progress.
	 */
	@PutMapping("/{userId}/investor-type")
	@PreAuthorize("hasAuthority('INVESTOR_TYPE_CHANGE')")
	public AdminUserDetail changeInvestorType(AuthenticatedUser actor, @PathVariable UUID userId,
			@Valid @RequestBody ChangeInvestorTypeRequest request) {
		return forViewer(actor, administration.changeInvestorType(actor.userId(), userId, request.investorType(),
				request.signupsJoinNetwork(), request.branchId(), request.reason()));
	}

	/** The branches an investor has belonged to, newest first. */
	@GetMapping("/{userId}/branches")
	@PreAuthorize("hasAuthority('USER_VIEW')")
	public List<InvestorBranchPeriod> branchHistory(AuthenticatedUser viewer, @PathVariable UUID userId) {
		access.requireInvestor(viewer, userId);
		return investorBranches.history(userId);
	}

	/** Moves an investor to another branch. */
	@PutMapping("/{userId}/branch")
	@PreAuthorize("hasAuthority('INVESTOR_BRANCH_ASSIGN')")
	public AdminUserDetail changeInvestorBranch(AuthenticatedUser actor, @PathVariable UUID userId,
			@Valid @RequestBody InvestorBranchRequest request) {
		return forViewer(actor, administration.changeInvestorBranch(actor.userId(), userId, request.branchId(),
				request.reason()));
	}

	/** Reopens a closed account. If its deletion was scheduled, that is cancelled. */
	@PostMapping("/{userId}/enable")
	@PreAuthorize("hasAuthority('USER_DISABLE')")
	public AdminUserDetail enable(AuthenticatedUser actor, @PathVariable UUID userId,
			@Valid @RequestBody ReasonRequest request) {
		return forViewer(actor, administration.enable(actor.userId(), userId, request.reason()));
	}

}
