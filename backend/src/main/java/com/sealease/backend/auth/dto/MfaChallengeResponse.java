package com.sealease.backend.auth.dto;

import java.time.Instant;

/**
 * The password was right; a code from the authenticator app is needed to finish signing in (202 from login).
 * {@code enrollmentRequired}: the account has no authenticator yet (a staff member's first sign-in, or after a reset),
 * so the client shows {@code secret} as a QR code of {@code otpauthUri} for the user to add, then sends its first code.
 * {@code emailReset}: the account may ask for an emailed code instead of its authenticator (investors, not staff).
 */
public record MfaChallengeResponse(
		boolean mfaRequired,
		String mfaToken,
		Instant expiresAt,
		boolean enrollmentRequired,
		String secret,
		String otpauthUri,
		boolean emailReset) {

	@Override
	public String toString() {
		return "MfaChallengeResponse[expiresAt=" + expiresAt + ", enrollmentRequired=" + enrollmentRequired + "]";
	}

}
