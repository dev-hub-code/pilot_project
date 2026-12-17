package com.sealease.backend.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Asks for an emailed code at the second step of a sign-in. */
public record MfaResetCodeRequest(@NotBlank @Size(max = 100) String mfaToken) {

	@Override
	public String toString() {
		return "MfaResetCodeRequest[]";
	}

}
