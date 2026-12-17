package com.sealease.backend.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Starts turning on two-step sign-in, confirmed with the password. */
public record MfaEnrollRequest(@NotBlank @Size(max = 128) String password) {

	@Override
	public String toString() {
		return "MfaEnrollRequest[]";
	}

}
