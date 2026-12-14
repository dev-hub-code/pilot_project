package com.sealease.backend.privacy.controller;

import com.sealease.backend.privacy.dto.PrivacyConsentRequest;
import com.sealease.backend.privacy.dto.PrivacyConsentStatus;
import com.sealease.backend.privacy.dto.PublicPrivacyNotice;
import com.sealease.backend.privacy.service.PrivacyRequestService;
import com.sealease.backend.privacy.service.PrivacyService;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The privacy notice in force, for anyone, and the signed-in person's agreement to it. */
@RestController
public class PrivacyController {

	private final PrivacyService privacy;
	private final PrivacyRequestService requests;

	public PrivacyController(PrivacyService privacy, PrivacyRequestService requests) {
		this.privacy = privacy;
		this.requests = requests;
	}

	@GetMapping("/api/v1/public/privacy-notice")
	public PublicPrivacyNotice current() {
		return new PublicPrivacyNotice(privacy.current().orElse(null));
	}

	@GetMapping("/api/v1/users/me/privacy-consent")
	public PrivacyConsentStatus status(AuthenticatedUser user) {
		return privacy.statusOf(user.userId());
	}

	@PostMapping("/api/v1/users/me/privacy-consent")
	public PrivacyConsentStatus agree(AuthenticatedUser user, @Valid @RequestBody PrivacyConsentRequest request) {
		requests.agree(user.userId(), request.version());
		return privacy.statusOf(user.userId());
	}

}
