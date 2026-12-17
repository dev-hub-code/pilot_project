package com.sealease.backend.auth.dto;

import java.time.Instant;
import java.util.List;

/**
 * The tokens of a sign-in finished with a code. {@code recoveryCodes} is set only when the authenticator was added just
 * now: shown to the user once, never again.
 */
public record MfaSignInResponse(
		String tokenType,
		String accessToken,
		Instant accessTokenExpiresAt,
		String refreshToken,
		Instant refreshTokenExpiresAt,
		List<String> recoveryCodes) {

	public static MfaSignInResponse of(AuthTokensResponse tokens, List<String> recoveryCodes) {
		return new MfaSignInResponse(tokens.tokenType(), tokens.accessToken(), tokens.accessTokenExpiresAt(),
				tokens.refreshToken(), tokens.refreshTokenExpiresAt(), recoveryCodes);
	}

	@Override
	public String toString() {
		return "MfaSignInResponse[accessTokenExpiresAt=" + accessTokenExpiresAt + "]";
	}

}
