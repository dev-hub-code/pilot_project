package com.sealease.backend.privacy.controller;

import java.util.Map;
import java.util.UUID;

import com.sealease.backend.privacy.dto.CreatePrivacyRequest;
import com.sealease.backend.privacy.dto.Nominee;
import com.sealease.backend.privacy.dto.PrivacyOverview;
import com.sealease.backend.privacy.service.PersonalDataExport;
import com.sealease.backend.privacy.service.PrivacyRequestService;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in person's rights over their own data. */
@RestController
@RequestMapping("/api/v1/users/me/privacy")
public class PrivacyRightsController {

	private final PrivacyRequestService requests;
	private final PersonalDataExport export;

	public PrivacyRightsController(PrivacyRequestService requests, PersonalDataExport export) {
		this.requests = requests;
		this.export = export;
	}

	@GetMapping
	public PrivacyOverview overview(AuthenticatedUser user) {
		return requests.overview(user.userId());
	}

	@GetMapping("/export")
	public ResponseEntity<Map<String, Object>> export(AuthenticatedUser user) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(export.export(user.userId()));
	}

	@PostMapping("/requests")
	public PrivacyOverview create(AuthenticatedUser user, @Valid @RequestBody CreatePrivacyRequest request) {
		return requests.create(user.userId(), request);
	}

	@PostMapping("/requests/{requestId}/cancel")
	public PrivacyOverview cancel(AuthenticatedUser user, @PathVariable UUID requestId) {
		return requests.cancel(user.userId(), requestId);
	}

	@PostMapping("/withdraw-consent")
	public PrivacyOverview withdrawConsent(AuthenticatedUser user) {
		return requests.withdrawConsent(user.userId());
	}

	@PutMapping("/nominee")
	public PrivacyOverview nominate(AuthenticatedUser user, @Valid @RequestBody Nominee nominee) {
		return requests.nominate(user.userId(), nominee);
	}

	@DeleteMapping("/nominee")
	public PrivacyOverview removeNominee(AuthenticatedUser user) {
		return requests.removeNominee(user.userId());
	}

}
