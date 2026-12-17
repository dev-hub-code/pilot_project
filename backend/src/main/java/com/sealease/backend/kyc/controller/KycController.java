package com.sealease.backend.kyc.controller;

import com.sealease.backend.kyc.dto.KycFiles;
import com.sealease.backend.kyc.dto.KycSubmissionRequest;
import com.sealease.backend.kyc.dto.KycSubmissionResponse;
import com.sealease.backend.kyc.service.KycService;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/users/me/kyc")
public class KycController {

	private final KycService kyc;

	public KycController(KycService kyc) {
		this.kyc = kyc;
	}

	/** Latest submission, or 204 when the user has never submitted. */
	@GetMapping
	public ResponseEntity<KycSubmissionResponse> latest(AuthenticatedUser user) {
		return kyc.latestFor(user.userId()).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
	}

	/**
	 * Multipart: a JSON part {@code submission} plus file parts {@code aadhaarFront} and {@code aadhaarBack} (the two
	 * sides of the Aadhaar card, always together), {@code panCard} and {@code signature}.
	 */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public KycSubmissionResponse submit(AuthenticatedUser user,
			@Valid @RequestPart("submission") KycSubmissionRequest submission,
			@RequestPart(value = "aadhaarFront", required = false) MultipartFile aadhaarFront,
			@RequestPart(value = "aadhaarBack", required = false) MultipartFile aadhaarBack,
			@RequestPart(value = "panCard", required = false) MultipartFile panCard,
			@RequestPart(value = "signature", required = false) MultipartFile signature) {
		return kyc.submit(user.userId(), submission, new KycFiles(aadhaarFront, aadhaarBack, panCard, signature));
	}

}
