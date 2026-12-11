package com.sealease.backend.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The second step of a sign-in: the challenge token and a 6-digit authenticator code or a recovery code. */
public record MfaVerifyRequest(
		@NotBlank @Size(max = 100) String mfaToken,
		@NotBlank @Size(max = 20) String code) {

	@Override
	public String toString() {
		return "MfaVerifyRequest[]";
	}

}
