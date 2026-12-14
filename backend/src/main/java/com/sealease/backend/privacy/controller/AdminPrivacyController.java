package com.sealease.backend.privacy.controller;

import com.sealease.backend.privacy.service.PrivacyService;
import com.sealease.backend.security.AuthenticatedUser;
import com.sealease.backend.terms.dto.TermsRequest;
import com.sealease.backend.terms.dto.TermsView;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The privacy notice's wording: read, and publish as a new version. Whoever writes the terms writes this. */
@RestController
@RequestMapping("/api/v1/admin/privacy-notice")
@PreAuthorize("hasAuthority('TERMS_MANAGE')")
public class AdminPrivacyController {

	private final PrivacyService privacy;

	public AdminPrivacyController(PrivacyService privacy) {
		this.privacy = privacy;
	}

	@GetMapping
	public TermsView view() {
		return privacy.view();
	}

	@PutMapping
	public TermsView.Version publish(AuthenticatedUser actor, @Valid @RequestBody TermsRequest request) {
		return privacy.publish(actor.userId(), request);
	}

}
