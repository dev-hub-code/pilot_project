package com.sealease.backend.auth.mfa;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TotpTest {

	/** RFC 6238 appendix B's SHA-1 key, "12345678901234567890". */
	private static final String RFC_SECRET = Totp.base32("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

	@Test
	void matchesTheRfc6238TestVectors() {
		// The RFC's 8-digit values, of which authenticator apps show the last 6.
		assertThat(code(59)).isEqualTo("287082");
		assertThat(code(1111111109)).isEqualTo("081804");
		assertThat(code(1234567890)).isEqualTo("005924");
		assertThat(code(2000000000)).isEqualTo("279037");
	}

	@Test
	void base32RoundTrips() {
		assertThat(RFC_SECRET).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
		String secret = Totp.newSecret();
		assertThat(secret).hasSize(32).matches("[A-Z2-7]+");
		assertThat(Totp.base32(Totp.decodeBase32(secret))).isEqualTo(secret);
	}

	@Test
	void acceptsOneStepEitherSideButNotFurtherAndNeverTwice() {
		Instant now = Instant.ofEpochSecond(1_800_000_000L);
		long step = Totp.stepAt(now);
		String previous = Totp.codeAt(Totp.decodeBase32(RFC_SECRET), step - 1);
		String tooOld = Totp.codeAt(Totp.decodeBase32(RFC_SECRET), step - 2);
		String current = Totp.codeAt(Totp.decodeBase32(RFC_SECRET), step);

		assertThat(Totp.matchingStep(RFC_SECRET, previous, now, null)).hasValue(step - 1);
		assertThat(Totp.matchingStep(RFC_SECRET, tooOld, now, null)).isEmpty();
		assertThat(Totp.matchingStep(RFC_SECRET, current, now, step)).isEmpty();
		assertThat(Totp.matchingStep(RFC_SECRET, previous, now, step - 1)).isEmpty();
		assertThat(Totp.matchingStep(RFC_SECRET, "12345", now, null)).isEmpty();
		assertThat(Totp.matchingStep(RFC_SECRET, "abcdef", now, null)).isEmpty();
	}

	@Test
	void theOtpauthLinkNamesTheIssuerAndAccount() {
		assertThat(Totp.otpauthUri("SeaLease", "a.b+c@sealease.in", "ABC"))
			.isEqualTo("otpauth://totp/SeaLease:a.b%2Bc%40sealease.in?secret=ABC&issuer=SeaLease&algorithm=SHA1&digits=6&period=30");
	}

	private static String code(long epochSeconds) {
		return Totp.codeAt(Totp.decodeBase32(RFC_SECRET), Totp.stepAt(Instant.ofEpochSecond(epochSeconds)));
	}

}
