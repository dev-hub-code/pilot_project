package com.sealease.backend.auth.mfa;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An authenticator app for tests: keeps each account's secret from its enrollment and makes codes for it. Accounts are
 * keyed by user id, not email: test contexts may each have their own database, where the same email (the bootstrap
 * admin's) is a different account with its own secret. A code is
 * accepted once per 30-second step (and one step either side), so it hands out each step once, waiting for the next
 * when a test signs the same account in more often than that.
 */
public final class TestAuthenticator {

	private static final Map<UUID, String> SECRETS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_STEP = new ConcurrentHashMap<>();

	private TestAuthenticator() {
	}

	/** Keeps the step its enrollment code used: the server will not take that step again. */
	public static void remember(UUID account, String secret) {
		SECRETS.put(account, secret);
	}

	public static void forget(UUID account) {
		SECRETS.remove(account);
		LAST_STEP.remove(account);
	}

	public static String secretOf(UUID account) {
		return SECRETS.get(account);
	}

	/** A code for the account's current secret that it has not used yet. */
	public static synchronized String nextCode(UUID account) throws InterruptedException {
		String secret = SECRETS.get(account);
		if (secret == null) {
			throw new IllegalStateException("No authenticator secret known for " + account);
		}
		return nextCode(account, secret);
	}

	/** A code for {@code secret} (an enrollment's, before it is remembered) the account has not used yet. */
	public static synchronized String nextCode(UUID account, String secret) throws InterruptedException {
		while (true) {
			long current = Totp.stepAt(Instant.now());
			long last = LAST_STEP.getOrDefault(account, Long.MIN_VALUE);
			long step = Math.max(current - 1, last + 1);
			if (step <= current + 1) {
				LAST_STEP.put(account, step);
				return Totp.codeAt(Totp.decodeBase32(secret), step);
			}
			Thread.sleep(1_000);
		}
	}

	/** The code for {@code secret} at a given time: for tests of the time window and replays. */
	public static String codeAt(String secret, Instant time) {
		return Totp.codeAt(Totp.decodeBase32(secret), Totp.stepAt(time));
	}

}
