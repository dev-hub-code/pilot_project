package com.sealease.backend.privacy.controller;

import java.util.UUID;

import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.privacy.retention.AccountClosures;
import com.sealease.backend.privacy.retention.AccountDeletion;
import com.sealease.backend.security.AuthenticatedUser;
import com.sealease.backend.user.service.UserAdministrationService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Tells staff looking at an account whether its deletion was asked for, is scheduled or is done. */
@RestController
public class AdminAccountDeletionController {

	private final BranchAccess access;
	private final AccountClosures closures;
	private final UserAdministrationService administration;

	public AdminAccountDeletionController(AccountClosures closures, UserAdministrationService administration, BranchAccess access) {
		this.access = access;
		this.closures = closures;
		this.administration = administration;
	}

	@GetMapping("/api/v1/admin/users/{userId}/deletion")
	@PreAuthorize("hasAuthority('USER_VIEW')")
	public AccountDeletion deletion(AuthenticatedUser viewer, @PathVariable UUID userId) {
		access.requireInvestor(viewer, userId);
		// Not found for an account this viewer may not see.
		administration.detail(userId, !viewer.hasPermission(PermissionCode.STAFF_ACCOUNT_VIEW.name()));
		return closures.deletion(userId);
	}

}
