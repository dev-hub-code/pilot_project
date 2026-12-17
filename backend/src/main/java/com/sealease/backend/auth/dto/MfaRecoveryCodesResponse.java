package com.sealease.backend.auth.dto;

import java.util.List;

/** The recovery codes of an authenticator that was just added: shown to the user once, never again. */
public record MfaRecoveryCodesResponse(List<String> recoveryCodes) {

	@Override
	public String toString() {
		return "MfaRecoveryCodesResponse[]";
	}

}
