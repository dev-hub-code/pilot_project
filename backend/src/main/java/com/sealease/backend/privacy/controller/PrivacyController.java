package com.sealease.backend.privacy.controller;

import com.sealease.backend.privacy.dto.PrivacyConsentRequest;
import com.sealease.backend.privacy.dto.PrivacyConsentStatus;
import com.sealease.backend.privacy.dto.PublicPrivacyNotice;
import com.sealease.backend.privacy.service.ConsentSource;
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

	public PrivacyController(PrivacyService privacy) {
		this.privacy = privacy;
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
		privacy.agree(user.userId(), request.version(), ConsentSource.SIGNED_IN);
		return privacy.statusOf(user.userId());
	}

}
