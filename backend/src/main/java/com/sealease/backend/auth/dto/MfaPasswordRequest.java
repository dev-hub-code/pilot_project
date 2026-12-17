package com.sealease.backend.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Turns two-step sign-in on (its first step) or off, confirmed with the password. */
public record MfaPasswordRequest(@NotBlank @Size(max = 128) String password) {

	@Override
	public String toString() {
		return "MfaPasswordRequest[]";
	}

}
