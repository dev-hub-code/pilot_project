package com.sealease.backend.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Turns off two-step sign-in: the password, and a code from the authenticator, a recovery code or an emailed code. */
public record MfaDisableRequest(
		@NotBlank @Size(max = 128) String password,
		@NotBlank @Size(max = 20) String code) {

	@Override
	public String toString() {
		return "MfaDisableRequest[]";
	}

}
