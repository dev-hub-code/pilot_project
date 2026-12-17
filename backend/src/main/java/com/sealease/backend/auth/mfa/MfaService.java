package com.sealease.backend.auth.mfa;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.auth.dto.MfaChallengeResponse;
import com.sealease.backend.auth.dto.MfaStatusResponse;
import com.sealease.backend.auth.entity.SessionRevocationReason;
import com.sealease.backend.auth.service.SessionService;
import com.sealease.backend.common.crypto.FieldEncryptor;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.role.service.UserRoleService;
import com.sealease.backend.user.entity.User;
import com.sealease.backend.user.entity.UserStatus;
import com.sealease.backend.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Multi-factor sign-in with an authenticator app (TOTP). Every staff account must use it: once the password is right,
 * sign-in only finishes with a code from the app, and a staff member without one sets it up there and then. Each
 * account also gets one-time recovery codes for when the phone is not at hand, and an administrator holding
 * {@code USER_MFA_RESET} can remove the authenticator of someone who lost both.
 *
 * <p>Transactions are explicit: a wrong code must commit its failed attempt (and audit record) and then fail.
 */
@Service
public class MfaService {

	static final String ISSUER = "SeaLease";
	static final Duration CHALLENGE_TTL = Duration.ofMinutes(10);
	static final int MAX_ATTEMPTS = 5;
	static final int RECOVERY_CODES = 10;
	private static final String SECRET_CONTEXT = "user_mfa.secret";
	private static final String RECOVERY_CONTEXT = "mfa_recovery_code";
	private static final String ENTITY_USER = "USER";
	/** No 0/o, 1/l/i: recovery codes are read off paper. */
	private static final String RECOVERY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
	private static final SecureRandom RANDOM = new SecureRandom();

	private final UserMfaRepository authenticators;
	private final MfaRecoveryCodeRepository recoveryCodes;
	private final MfaChallengeRepository challenges;
	private final UserRepository users;
	private final UserRoleService userRoles;
	private final SessionService sessions;
	private final FieldEncryptor encryptor;
	private final AuditService audit;
	private final Clock clock;
	private final TransactionTemplate tx;

	public MfaService(UserMfaRepository authenticators, MfaRecoveryCodeRepository recoveryCodes,
			MfaChallengeRepository challenges, UserRepository users, UserRoleService userRoles, SessionService sessions,
			FieldEncryptor encryptor,
			AuditService audit, Clock clock, PlatformTransactionManager transactionManager) {
		this.authenticators = authenticators;
		this.recoveryCodes = recoveryCodes;
		this.challenges = challenges;
		this.users = users;
		this.userRoles = userRoles;
		this.sessions = sessions;
		this.encryptor = encryptor;
		this.audit = audit;
		this.clock = clock;
		this.tx = new TransactionTemplate(transactionManager);
	}

	/**
	 * Staff sign in with a code. Only staff ever add an authenticator (at their first sign-in), and the investor sign-in
	 * has no code step: someone whose staff roles were removed signs in with the password alone, as any investor does.
	 * Their authenticator is kept and asked for again if they become staff again.
	 */
	public boolean isRequired(UUID userId) {
		return isStaff(userId);
	}

	/**
	 * Opens the second step of a sign-in whose password was right. An account without an authenticator gets a new
	 * secret to add to its app, which takes effect only once a code from it is confirmed.
	 */
	public MfaChallengeResponse begin(UUID userId) {
		return tx.execute(status -> {
			Instant now = clock.instant();
			User user = user(userId);
			challenges.retireOpen(userId, now);
			String token = newToken();
			Instant expiresAt = now.plus(CHALLENGE_TTL);
			// The authenticator row decides, not the users.mfa_enabled flag that mirrors it.
			if (authenticators.existsById(userId)) {
				challenges.save(new MfaChallenge(userId, sha256(token), null, now, expiresAt));
				return new MfaChallengeResponse(true, token, expiresAt, false, null, null);
			}
			String secret = Totp.newSecret();
			challenges.save(new MfaChallenge(userId, sha256(token), encryptor.encrypt(secret, SECRET_CONTEXT), now,
					expiresAt));
			return new MfaChallengeResponse(true, token, expiresAt, true, secret,
					Totp.otpauthUri(ISSUER, user.getEmail(), secret));
		});
	}

	/** The result of a code that was right: whose sign-in it finishes, and the recovery codes of a new authenticator. */
	public record Verified(UUID userId, List<String> recoveryCodes) {
	}

	/**
	 * Checks the code for a sign-in's second step: an authenticator code, or a recovery code (used up by this).
	 * Confirming the first code of a new authenticator turns it on and issues the recovery codes.
	 *
	 * @throws BusinessException {@code MFA_CODE_INVALID} for a wrong code, {@code MFA_CHALLENGE_EXPIRED} when the step
	 *     is no longer valid (expired, already used, or out of attempts): the user signs in again
	 */
	public Verified verify(String token, String code) {
		Outcome outcome = tx.execute(status -> check(token, normalize(code)));
		return switch (outcome) {
			case Outcome.Success success -> success.verified();
			case Outcome.Expired ignored -> throw new BusinessException(ErrorCode.MFA_CHALLENGE_EXPIRED,
					"This sign-in has expired; sign in again");
			case Outcome.Wrong wrong when wrong.lastAttempt() -> throw new BusinessException(
					ErrorCode.MFA_CHALLENGE_EXPIRED, "Too many wrong codes; sign in again");
			case Outcome.Wrong ignored -> throw new BusinessException(ErrorCode.MFA_CODE_INVALID,
					"That code is not right; try again");
		};
	}

	private sealed interface Outcome {
		record Success(Verified verified) implements Outcome {
		}

		record Expired() implements Outcome {
		}

		record Wrong(boolean lastAttempt) implements Outcome {
		}
	}

	private Outcome check(String token, String code) {
		Instant now = clock.instant();
		MfaChallenge challenge = challenges.findByTokenHashForUpdate(sha256(token)).orElse(null);
		if (challenge == null || !challenge.isUsableAt(now)) {
			return new Outcome.Expired();
		}
		UUID userId = challenge.getUserId();
		// The password step was right when the challenge opened, not necessarily now: an account suspended or
		// closed since (which ends its sessions), or whose password changed, must not finish this sign-in.
		User user = user(userId);
		if (user.getStatus() != UserStatus.ACTIVE || user.getPasswordChangedAt().isAfter(challenge.getCreatedAt())) {
			challenge.markUsed(now);
			return new Outcome.Expired();
		}
		if (challenge.isEnrollment()) {
			String secret = encryptor.decrypt(challenge.getPendingSecretEncrypted(), SECRET_CONTEXT);
			OptionalLong step = Totp.matchingStep(secret, code, now, null);
			if (step.isPresent()) {
				challenge.markUsed(now);
				return new Outcome.Success(new Verified(userId, enroll(userId, challenge.getPendingSecretEncrypted(),
						step.getAsLong(), now)));
			}
			return wrongCode(challenge, userId, now);
		}
		UserMfa authenticator = authenticators.findForUpdate(userId).orElse(null);
		if (authenticator == null) {
			// Reset while this sign-in was open.
			challenge.markUsed(now);
			return new Outcome.Expired();
		}
		String secret = encryptor.decrypt(authenticator.getSecretEncrypted(), SECRET_CONTEXT);
		OptionalLong step = Totp.matchingStep(secret, code, now, authenticator.getLastUsedStep());
		if (step.isPresent()) {
			authenticator.markUsed(step.getAsLong());
			challenge.markUsed(now);
			return new Outcome.Success(new Verified(userId, null));
		}
		MfaRecoveryCode recovery = recoveryCodes.findUnused(userId, recoveryHash(code)).orElse(null);
		if (recovery != null) {
			recovery.markUsed(now);
			challenge.markUsed(now);
			audit.record(AuditRecord.of(userId, AuditAction.MFA_RECOVERY_CODE_USED, ENTITY_USER, userId)
				.withNewValue(Map.of("recoveryCodesLeft", recoveryCodes.countUnused(userId))));
			return new Outcome.Success(new Verified(userId, null));
		}
		return wrongCode(challenge, userId, now);
	}

	private Outcome.Wrong wrongCode(MfaChallenge challenge, UUID userId, Instant now) {
		boolean last = challenge.registerFailedAttempt(MAX_ATTEMPTS, now);
		audit.record(AuditRecord.of(userId, AuditAction.MFA_VERIFICATION_FAILED, ENTITY_USER, userId)
			.withNewValue(Map.of("lastAttempt", last)));
		return new Outcome.Wrong(last);
	}

	private List<String> enroll(UUID userId, String secretEncrypted, long step, Instant now) {
		if (authenticators.existsById(userId)) {
			// Added from another sign-in meanwhile: never overwrite an authenticator.
			throw new BusinessException(ErrorCode.MFA_CHALLENGE_EXPIRED, "Two-step sign-in is already set up; sign in again");
		}
		authenticators.save(new UserMfa(userId, secretEncrypted, now, step));
		user(userId).setMfaEnabled(true);
		List<String> codes = replaceRecoveryCodes(userId, now);
		audit.record(AuditRecord.of(userId, AuditAction.MFA_ENROLLED, ENTITY_USER, userId));
		return codes;
	}

	private List<String> replaceRecoveryCodes(UUID userId, Instant now) {
		recoveryCodes.deleteByUserId(userId);
		List<String> codes = new ArrayList<>(RECOVERY_CODES);
		for (int i = 0; i < RECOVERY_CODES; i++) {
			String code = newRecoveryCode();
			codes.add(code);
			recoveryCodes.save(new MfaRecoveryCode(userId, recoveryHash(normalize(code)), now));
		}
		return List.copyOf(codes);
	}

	/**
	 * Removes an account's authenticator and recovery codes, for someone who lost their phone: they set up a new one at
	 * their next sign-in. Not for one's own account, and only by someone who holds
	 * every permission the account has. Signs the account out everywhere.
	 */
	public void reset(UUID actorId, UUID userId, String reason) {
		if (actorId.equals(userId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "Another administrator must reset your multi-factor sign-in");
		}
		tx.executeWithoutResult(status -> {
			User user = user(userId);
			if (!authenticators.existsById(userId)) {
				throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
						"This account has no authenticator app to reset");
			}
			userRoles.requireActorCovers(actorId, userId);
			Instant now = clock.instant();
			authenticators.deleteById(userId);
			recoveryCodes.deleteByUserId(userId);
			challenges.retireOpen(userId, now);
			user.setMfaEnabled(false);
			int revoked = sessions.revokeAll(userId, SessionRevocationReason.MFA_RESET);
			audit.record(AuditRecord.of(actorId, AuditAction.MFA_RESET, ENTITY_USER, userId)
				.withNewValue(Map.of("reason", reason.strip(), "sessionsRevoked", revoked)));
		});
	}

	public MfaStatusResponse status(UUID userId) {
		return tx.execute(status -> {
			UserMfa authenticator = authenticators.findById(userId).orElse(null);
			return new MfaStatusResponse(authenticator != null, isStaff(userId),
					authenticator == null ? null : authenticator.getEnrolledAt(),
					authenticator == null ? 0 : recoveryCodes.countUnused(userId));
		});
	}

	private boolean isStaff(UUID userId) {
		return userRoles.authoritiesOf(userId).permissions().stream().anyMatch(PermissionCode::isAdministrative);
	}

	private User user(UUID userId) {
		return users.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
	}

	/** Spaces and dashes are ignored, and case: "123 456", "ABCD-EFGH" and "abcdefgh" are fine. */
	private static String normalize(String code) {
		return code == null ? "" : code.replaceAll("[\\s-]", "").toLowerCase(Locale.ROOT);
	}

	private String recoveryHash(String normalizedCode) {
		return encryptor.fingerprint(normalizedCode, RECOVERY_CONTEXT);
	}

	/** "abcd-efgh": 8 characters from a 31-letter alphabet, about 40 bits. */
	private static String newRecoveryCode() {
		StringBuilder code = new StringBuilder(9);
		for (int i = 0; i < 8; i++) {
			if (i == 4) {
				code.append('-');
			}
			code.append(RECOVERY_ALPHABET.charAt(RANDOM.nextInt(RECOVERY_ALPHABET.length())));
		}
		return code.toString();
	}

	private static String newToken() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private static String sha256(String token) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
				.digest(token.getBytes(StandardCharsets.US_ASCII)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 unavailable", ex);
		}
	}

}
