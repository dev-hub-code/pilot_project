package com.sealease.backend.auth.mfa;

import com.sealease.backend.auth.config.AuthProperties;
import com.sealease.backend.auth.service.VerificationCodes;
import com.sealease.backend.common.mail.BrandedEmail;
import com.sealease.backend.common.ratelimit.FixedWindowRateLimiter;
import com.sealease.backend.user.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * The emailed codes that stand in for an investor's lost authenticator. They follow the rules of "forgot password" codes
 * (how long one works, wrong guesses allowed, how many an address is sent), and take part in the caller's transaction.
 */
@Component
class MfaEmailCodes {

	private static final Logger log = LoggerFactory.getLogger(MfaEmailCodes.class);

	enum Check {
		RIGHT, WRONG,
		/** Wrong, and the last guess allowed: the code no longer works. */
		USED_UP,
		/** No code was sent, or it has expired or been used. */
		NONE
	}

	private final MfaEmailCodeRepository codes;
	private final JavaMailSender mail;
	private final AuthProperties properties;
	private final Clock clock;
	private final FixedWindowRateLimiter perAccount;

	MfaEmailCodes(MfaEmailCodeRepository codes, JavaMailSender mail, AuthProperties properties, Clock clock) {
		this.codes = codes;
		this.mail = mail;
		this.properties = properties;
		this.clock = clock;
		AuthProperties.Limit limit = properties.rateLimit().passwordResetPerAddress();
		this.perAccount = new FixedWindowRateLimiter(limit.requests(), limit.window(), clock);
	}

	Duration ttl() {
		return properties.passwordReset().codeTtl();
	}

	/** Emails the account a new code once the transaction commits, retiring any earlier one. */
	void send(User user) {
		UUID userId = user.getId();
		perAccount.acquire(userId.toString());
		Instant now = clock.instant();
		codes.retireUnused(userId, now);
		String code = VerificationCodes.generate();
		codes.save(new MfaEmailCode(userId, VerificationCodes.hash(userId, code), now, now.plus(ttl())));
		String email = user.getEmail();
		String firstName = user.getFirstName();
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				deliver(userId, email, firstName, code);
			}
		});
	}

	/** Checks a code and uses it up when right. A wrong guess is counted, so the caller must commit. */
	Check check(UUID userId, String code) {
		Instant now = clock.instant();
		MfaEmailCode current = codes.findFirstByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(userId)
			.filter(c -> c.isUsableAt(now)).orElse(null);
		if (current == null) {
			return Check.NONE;
		}
		if (current.hasCodeHash(VerificationCodes.hash(userId, code))) {
			current.markUsed(now);
			return Check.RIGHT;
		}
		return current.registerFailedAttempt(properties.passwordReset().maxAttempts(), now) ? Check.USED_UP : Check.WRONG;
	}

	void retire(UUID userId) {
		codes.retireUnused(userId, clock.instant());
	}

	/** Best effort: a failure is logged, and the user can ask for another code. */
	private void deliver(UUID userId, String email, String firstName, String code) {
		String appUrl = properties.emailVerification().appUrl().replaceAll("/+$", "");
		long minutes = ttl().toMinutes();
		BrandedEmail message = BrandedEmail.builder(code + " is your SeaLease two-step sign-in reset code", appUrl)
			.preheader("Your reset code is " + code + ". It works for " + minutes + " minutes.")
			.greeting(firstName)
			.paragraph("You asked to turn off two-step sign-in because you can't use your authenticator app. Enter this"
					+ " code where you asked for it:")
			.code(code)
			.paragraph("The code works for " + minutes + " minutes. Your authenticator app and recovery codes for SeaLease"
					+ " then stop working; you can set up two-step sign-in again in Settings.")
			.note("Never share this code: SeaLease will never ask you for it. If you did not ask for it, someone knows your"
					+ " password: do not use the code, and change your password now.")
			.build();
		try {
			mail.send(message.message(properties.emailVerification().from(), email));
			log.debug("Sent a two-step sign-in reset code to user {}", userId);
		}
		catch (MailException ex) {
			log.warn("Could not send a two-step sign-in reset code to user {}", userId, ex);
		}
	}

}
