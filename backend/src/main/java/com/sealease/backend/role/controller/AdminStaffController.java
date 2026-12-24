package com.sealease.backend.role.controller;

import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.auth.dto.MfaStatusResponse;
import com.sealease.backend.auth.mfa.MfaService;
import com.sealease.backend.common.api.ReasonRequest;
import com.sealease.backend.role.dto.CreateStaffRequest;
import com.sealease.backend.role.dto.StaffCredentialsResponse;
import com.sealease.backend.role.service.CredentialsEmailSender;
import com.sealease.backend.role.service.StaffAccountService;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Employee accounts. Responses carry a temporary password, so they are never cached. The credentials are
 * also emailed to the employee, once the account change has been saved.
 */
@RestController
public class AdminStaffController {

	private final BranchAccess access;
	private final StaffAccountService staff;
	private final CredentialsEmailSender credentialsEmail;
	private final MfaService mfa;

	public AdminStaffController(StaffAccountService staff, CredentialsEmailSender credentialsEmail, MfaService mfa, BranchAccess access) {
		this.access = access;
		this.staff = staff;
		this.credentialsEmail = credentialsEmail;
		this.mfa = mfa;
	}

	@PostMapping("/api/v1/admin/staff")
	@PreAuthorize("hasAuthority('USER_ROLE_ASSIGN')")
	public ResponseEntity<StaffCredentialsResponse> create(AuthenticatedUser actor, @Valid @RequestBody CreateStaffRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
			.body(emailed(staff.create(actor.userId(), request), false));
	}

	@PostMapping("/api/v1/admin/users/{userId}/temporary-password")
	@PreAuthorize("hasAuthority('USER_ROLE_ASSIGN')")
	public ResponseEntity<StaffCredentialsResponse> resetPassword(AuthenticatedUser actor, @PathVariable UUID userId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(emailed(staff.resetPassword(actor.userId(), userId), true));
	}

	/** Whether the account signs in with an authenticator app, and how many recovery codes it has left. */
	@GetMapping("/api/v1/admin/users/{userId}/mfa")
	@PreAuthorize("hasAuthority('STAFF_ACCOUNT_VIEW') or hasAuthority('USER_MFA_RESET')")
	public MfaStatusResponse mfaStatus(AuthenticatedUser viewer, @PathVariable UUID userId) {
		access.requireColleague(viewer, userId);
		return mfa.status(userId);
	}

	/**
	 * Removes the account's authenticator app and recovery codes (lost phone) and signs it out everywhere: it sets up a
	 * new one at its next sign-in. The reason is audited.
	 */
	@PostMapping("/api/v1/admin/users/{userId}/mfa/reset")
	@PreAuthorize("hasAuthority('USER_MFA_RESET')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void resetMfa(AuthenticatedUser actor, @PathVariable UUID userId, @Valid @RequestBody ReasonRequest request) {
		mfa.reset(actor.userId(), userId, request.reason());
	}

	/** Sent after the service's transaction committed, so no email goes out for a change that was rolled back. */
	private StaffCredentialsResponse emailed(StaffCredentialsResponse credentials, boolean reset) {
		return credentials.withEmailed(credentialsEmail.send(credentials, reset));
	}

}
