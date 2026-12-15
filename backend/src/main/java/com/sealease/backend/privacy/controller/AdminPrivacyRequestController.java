package com.sealease.backend.privacy.controller;

import java.util.List;
import java.util.UUID;

import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.privacy.dto.AdminPrivacyRequest;
import com.sealease.backend.privacy.dto.ClosePrivacyRequest;
import com.sealease.backend.privacy.dto.Nominee;
import com.sealease.backend.privacy.dto.RecordDeletionRequest;
import com.sealease.backend.privacy.retention.AccountDeletion;
import com.sealease.backend.privacy.retention.DataErasure;
import com.sealease.backend.privacy.retention.RetentionStatus;
import com.sealease.backend.privacy.service.PrivacyRequestService;
import com.sealease.backend.security.AuthenticatedUser;
import com.sealease.backend.user.service.UserAdministrationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Staff answer people's requests about their personal data. */
@RestController
@PreAuthorize("hasAuthority('PRIVACY_REQUEST_MANAGE')")
public class AdminPrivacyRequestController {

	private final PrivacyRequestService requests;
	private final DataErasure erasure;
	private final UserAdministrationService administration;

	public AdminPrivacyRequestController(PrivacyRequestService requests, DataErasure erasure,
			UserAdministrationService administration) {
		this.requests = requests;
		this.erasure = erasure;
		this.administration = administration;
	}

	/** Not found for an account this viewer may not see: staff accounts need STAFF_ACCOUNT_VIEW. */
	private void requireVisible(AuthenticatedUser viewer, UUID userId) {
		administration.detail(userId, !viewer.hasPermission(PermissionCode.STAFF_ACCOUNT_VIEW.name()));
	}

	@GetMapping("/api/v1/admin/privacy-requests")
	public List<AdminPrivacyRequest> list(@RequestParam(defaultValue = "true") boolean open) {
		return requests.list(open);
	}

	/** How long data is kept, and what is past that now. */
	@GetMapping("/api/v1/admin/privacy-retention")
	public RetentionStatus retention() {
		return erasure.status();
	}

	@PostMapping("/api/v1/admin/privacy-requests/{requestId}/complete")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void complete(AuthenticatedUser actor, @PathVariable UUID requestId, @Valid @RequestBody ClosePrivacyRequest request) {
		requests.complete(actor.userId(), requestId, request.response());
	}

	@PostMapping("/api/v1/admin/privacy-requests/{requestId}/decline")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void decline(AuthenticatedUser actor, @PathVariable UUID requestId, @Valid @RequestBody ClosePrivacyRequest request) {
		requests.decline(actor.userId(), requestId, request.response());
	}

	/** Records a deletion request that did not come through the app. */
	@PostMapping("/api/v1/admin/users/{userId}/deletion-request")
	@ResponseStatus(HttpStatus.CREATED)
	public AccountDeletion recordDeletion(AuthenticatedUser actor, @PathVariable UUID userId,
			@Valid @RequestBody RecordDeletionRequest request) {
		// Employees' accounts are refused by the service itself, with its own message.
		return requests.recordDeletion(actor.userId(), userId, request);
	}

	/** 204 when the person named no one. */
	@GetMapping("/api/v1/admin/users/{userId}/nominee")
	public ResponseEntity<Nominee> nominee(AuthenticatedUser actor, @PathVariable UUID userId) {
		requireVisible(actor, userId);
		return requests.viewNominee(actor.userId(), userId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
	}

}
