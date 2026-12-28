package com.sealease.backend.auth.service;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.auth.config.AuthProperties;
import com.sealease.backend.auth.dto.AcceptInvitationRequest;
import com.sealease.backend.auth.dto.AuthTokensResponse;
import com.sealease.backend.auth.dto.ChangePasswordRequest;
import com.sealease.backend.auth.dto.CurrentUserResponse;
import com.sealease.backend.auth.dto.LoginRequest;
import com.sealease.backend.auth.dto.MfaChallengeResponse;
import com.sealease.backend.auth.dto.MfaRecoveryCodesResponse;
import com.sealease.backend.auth.dto.MfaSignInResponse;
import com.sealease.backend.auth.dto.MfaVerifyRequest;
import com.sealease.backend.auth.dto.RegisterRequest;
import com.sealease.backend.auth.dto.RegistrationResponse;
import com.sealease.backend.auth.entity.SessionRevocationReason;
import com.sealease.backend.auth.jwt.AccessTokenService;
import com.sealease.backend.auth.mfa.MfaService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.ratelimit.FixedWindowRateLimiter;
import com.sealease.backend.common.validation.PhoneNumbers;
import com.sealease.backend.common.web.ClientInfo;
import com.sealease.backend.demo.service.DemoAccountService;
import com.sealease.backend.privacy.service.ConsentSource;
import com.sealease.backend.privacy.service.PrivacyService;
import com.sealease.backend.terms.service.TermsService;
import com.sealease.backend.referral.service.ReferralService;
import com.sealease.backend.role.dto.UserAuthorities;
import com.sealease.backend.role.service.UserRoleService;
import com.sealease.backend.security.AuthenticatedUser;
import com.sealease.backend.user.dto.UserAccount;
import com.sealease.backend.user.entity.UserStatus;
import com.sealease.backend.user.service.CredentialVerification;
import com.sealease.backend.user.service.EmailNormalizer;
import com.sealease.backend.user.service.UserAccountService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Authentication use cases. Transactions are demarcated explicitly with {@link TransactionTemplate}
 * because several flows must <em>commit</em> state (failure counters, theft revocations) and then
 * report a failure to the client - which declarative rollback-on-exception would undo.
 */
@Service
@EnableConfigurationProperties(AuthProperties.class)
public class AuthService {

	private static final String ENTITY_USER = "USER";
	private static final String ENTITY_SESSION = "AUTH_SESSION";

	private final DemoAccountService demos;
	private final TermsService terms;
	private final PrivacyService privacy;
	private final UserAccountService accounts;
	private final EmailVerificationService emailVerification;
	private final UserRoleService userRoles;
	private final ReferralService referrals;
	private final SessionService sessions;
	private final AccessTokenService accessTokens;
	private final AuditService audit;
	private final AuthProperties properties;
	private final TransactionTemplate tx;
	private final InvestorInvitationService invitations;
	private final MfaService mfa;

	private final FixedWindowRateLimiter loginPerIp;
	private final FixedWindowRateLimiter loginPerEmail;
	private final FixedWindowRateLimiter registerPerIp;
	private final FixedWindowRateLimiter refreshPerIp;
	private final FixedWindowRateLimiter passwordChangePerUser;
	private final FixedWindowRateLimiter mfaChangePerUser;
	private final FixedWindowRateLimiter mfaResetPerIp;

	public AuthService(UserAccountService accounts, EmailVerificationService emailVerification, UserRoleService userRoles,
			ReferralService referrals, SessionService sessions, AccessTokenService accessTokens, AuditService audit,
			AuthProperties properties, PlatformTransactionManager transactionManager, DemoAccountService demos, TermsService terms, PrivacyService privacy,
			InvestorInvitationService invitations, MfaService mfa, Clock clock) {
		this.demos = demos;
		this.terms = terms;
		this.privacy = privacy;
		this.accounts = accounts;
		this.emailVerification = emailVerification;
		this.userRoles = userRoles;
		this.referrals = referrals;
		this.sessions = sessions;
		this.accessTokens = accessTokens;
		this.audit = audit;
		this.properties = properties;
		this.tx = new TransactionTemplate(transactionManager);
		this.invitations = invitations;
		this.mfa = mfa;

		AuthProperties.RateLimits limits = Objects.requireNonNull(properties.rateLimit(), "app.auth.rate-limit");
		this.loginPerIp = limiter(limits.loginPerIp(), clock);
		this.loginPerEmail = limiter(limits.loginPerEmail(), clock);
		this.registerPerIp = limiter(limits.registerPerIp(), clock);
		this.refreshPerIp = limiter(limits.refreshPerIp(), clock);
		this.passwordChangePerUser = limiter(limits.passwordChangePerUser(), clock);
		// Two-step sign-in changes are as sensitive as the password's, so the same limits apply to each.
		this.mfaChangePerUser = limiter(limits.passwordChangePerUser(), clock);
		this.mfaResetPerIp = limiter(limits.passwordResetPerIp(), clock);
	}

	/**
	 * Creates an investor account. When email verification is required the user is emailed a link and
	 * sent to confirm it ({@link RegistrationResponse}); otherwise they are signed in at once. An address
	 * that is never confirmed does not stop sign-in: {@link #currentUser} reports it so the app can ask.
	 *
	 * @return {@link AuthTokensResponse} or {@link RegistrationResponse}
	 */
	public Object register(RegisterRequest request, ClientInfo client) {
		registerPerIp.acquire(keyOf(client));
		boolean verify = emailVerification.isRequired();
		return tx.execute(status -> {
			UserAccount account = accounts.register(request.email(), request.password(), request.firstName(),
					request.lastName(), PhoneNumbers.require(request.phone(), request.phoneCountry()), !verify);
			userRoles.grantSystemRole(account.id(), properties.defaultRole());
			terms.accept(account.id());
			privacy.agree(account.id(), request.privacyNoticeVersion(), ConsentSource.SIGN_UP);
			if (request.referralCode() != null && !request.referralCode().isBlank()) {
				referrals.link(account.id(), request.referralCode());
			}
			if (verify) {
				emailVerification.sendLink(account);
				return new RegistrationResponse(true, account.email());
			}
			return openSession(account.id(), client, 0);
		});
	}

	/**
	 * Opens the network investor account a client was invited to, and signs them in: the address is the invitation's
	 * and is confirmed by their having followed the emailed link.
	 */
	public AuthTokensResponse acceptInvitation(AcceptInvitationRequest request, ClientInfo client) {
		registerPerIp.acquire(keyOf(client));
		return tx.execute(status -> openSession(invitations.accept(request), client, 0));
	}

	public void verifyEmail(String token) {
		emailVerification.verify(token);
	}

	public void verifyEmailCode(String email, String code, ClientInfo client) {
		emailVerification.verifyCode(email, code, client);
	}

	public void resendVerificationEmail(String email, ClientInfo client) {
		emailVerification.resend(email, client);
	}

	/**
	 * Checks the password. Staff, and anyone else with an authenticator app, then need a code from it:
	 * the answer is a {@link com.sealease.backend.auth.dto.MfaChallengeResponse} to finish with
	 * {@link #completeMfa}, and no session is opened yet.
	 *
	 * @return {@link AuthTokensResponse} or {@link com.sealease.backend.auth.dto.MfaChallengeResponse}
	 */
	public Object login(LoginRequest request, ClientInfo client) {
		String emailKey = EmailNormalizer.normalize(request.email());
		loginPerIp.acquire(keyOf(client));
		loginPerEmail.acquire(emailKey);

		// Commits on its own so failure counters and lockouts persist.
		CredentialVerification result = accounts.verifyCredentials(request.email(), request.password());
		return switch (result) {
			case CredentialVerification.Verified verified -> {
				// Only failures count per address: an office signs in from one, and guessing still runs out of attempts.
				loginPerIp.refund(keyOf(client));
				// With a second step the per-address limit stays: knowing the password must not buy unlimited
				// attempts at the code. It is lifted once the code is right.
				if (mfa.isRequired(verified.account().id())) {
					yield mfa.begin(verified.account().id());
				}
				loginPerEmail.reset(emailKey);
				// One session per user: signing in signs out every other device and browser.
				yield tx.execute(status -> {
					UUID userId = verified.account().id();
					int ended = sessions.revokeAll(userId, SessionRevocationReason.SIGNED_IN_ELSEWHERE);
					return openSession(userId, client, ended);
				});
			}
			case CredentialVerification.InvalidCredentials ignored ->
				throw new BusinessException(ErrorCode.INVALID_CREDENTIALS, "Invalid email or password");
			case CredentialVerification.Locked ignored -> throw new BusinessException(ErrorCode.ACCOUNT_LOCKED,
					"Account temporarily locked after repeated failed sign-in attempts; try again later");
			case CredentialVerification.Inactive ignored ->
				throw new BusinessException(ErrorCode.ACCOUNT_DISABLED, "This account is not active");
			case CredentialVerification.TemporaryPasswordExpired ignored ->
				throw new BusinessException(ErrorCode.TEMPORARY_PASSWORD_EXPIRED,
						"Your temporary password has expired; ask an administrator for a new one");
		};
	}

	/**
	 * The second step of a sign-in: a code from the authenticator app (or a recovery code) for the challenge the
	 * password step returned. Opens the session, ending the user's others as any sign-in does.
	 */
	public MfaSignInResponse completeMfa(MfaVerifyRequest request, ClientInfo client) {
		loginPerIp.acquire(keyOf(client));
		MfaService.Verified verified = mfa.verify(request.mfaToken(), request.code());
		loginPerIp.refund(keyOf(client));
		return MfaSignInResponse.of(finishSecondStep(verified.userId(), client), verified.recoveryCodes());
	}

	private AuthTokensResponse finishSecondStep(UUID userId, ClientInfo client) {
		loginPerEmail.reset(EmailNormalizer.normalize(accounts.getAccount(userId).email()));
		return tx.execute(status -> {
			int ended = sessions.revokeAll(userId, SessionRevocationReason.SIGNED_IN_ELSEWHERE);
			return openSession(userId, client, ended);
		});
	}

	/** At the second step of a sign-in: emails an investor who lost their authenticator a code to turn it off with. */
	public void requestMfaReset(String mfaToken, ClientInfo client) {
		mfaResetPerIp.acquire(keyOf(client));
		mfa.requestEmailReset(mfaToken);
	}

	/** Turns two-step sign-in off with the emailed code, and signs in. */
	public AuthTokensResponse completeMfaReset(MfaVerifyRequest request, ClientInfo client) {
		loginPerIp.acquire(keyOf(client));
		return finishSecondStep(mfa.resetWithEmailCode(request.mfaToken(), request.code()), client);
	}

	/**
	 * An investor starts turning two-step sign-in on, confirmed with their password. Their email address must be
	 * confirmed: it is the way back in without the phone.
	 */
	public MfaChallengeResponse beginMfaEnrollment(AuthenticatedUser user, String password) {
		mfaChangePerUser.acquire(user.userId().toString());
		accounts.requireEmailVerified(user.userId());
		accounts.confirmPassword(user.userId(), password);
		return mfa.beginEnrollment(user.userId());
	}

	public MfaRecoveryCodesResponse confirmMfaEnrollment(AuthenticatedUser user, MfaVerifyRequest request) {
		return new MfaRecoveryCodesResponse(mfa.confirmEnrollment(user.userId(), request.mfaToken(), request.code()));
	}

	/** An investor turns two-step sign-in off, confirmed with their password. */
	public void disableMfa(AuthenticatedUser user, String password) {
		mfaChangePerUser.acquire(user.userId().toString());
		accounts.confirmPassword(user.userId(), password);
		mfa.disable(user.userId());
	}

	public AuthTokensResponse refresh(String refreshToken, ClientInfo client) {
		refreshPerIp.acquire(keyOf(client));
		// The callback returns null on rejection instead of throwing, so revocations commit.
		AuthTokensResponse tokens = tx.execute(status -> {
			SessionService.RotationResult result = sessions.rotate(refreshToken);
			return switch (result) {
				case SessionService.RotationResult.Rejected rejected -> {
					if (rejected.reuseRevoked()) {
						audit.record(AuditRecord.of(rejected.userId(), AuditAction.TOKEN_REFRESH_REUSE_DETECTED,
								ENTITY_USER, rejected.userId()));
					}
					yield null;
				}
				case SessionService.RotationResult.Rotated rotated -> {
					UserAccount account = accounts.getAccount(rotated.userId());
					if (account.status() != UserStatus.ACTIVE) {
						sessions.revoke(rotated.sessionId(), SessionRevocationReason.ACCOUNT_INACTIVE);
						yield null;
					}
					UserAuthorities authorities = userRoles.authoritiesOf(account.id());
					AccessTokenService.IssuedAccessToken access = accessTokens.issue(account.id(),
							rotated.sessionId(), authorities, account.mustChangePassword());
					yield toResponse(access, rotated.refreshToken());
				}
			};
		});
		if (tokens == null) {
			throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN, "Refresh token is invalid or expired");
		}
		return tokens;
	}

	/** Idempotent: unknown or already-revoked tokens are accepted silently. */
	public void logout(String refreshToken) {
		tx.executeWithoutResult(status -> sessions.revokeByRefreshToken(refreshToken, SessionRevocationReason.LOGOUT)
			.ifPresent(userId -> audit.record(AuditRecord.of(userId, AuditAction.LOGOUT, ENTITY_USER, userId))));
	}

	public void logoutAll(AuthenticatedUser user) {
		tx.executeWithoutResult(status -> {
			int revoked = sessions.revokeAll(user.userId(), SessionRevocationReason.LOGOUT_ALL);
			audit.record(AuditRecord.of(user.userId(), AuditAction.LOGOUT_ALL, ENTITY_USER, user.userId())
				.withNewValue(Map.of("sessionsRevoked", revoked)));
		});
	}

	/** Changes the password and signs out every other session; the current one stays valid. */
	public void changePassword(AuthenticatedUser user, ChangePasswordRequest request) {
		passwordChangePerUser.acquire(user.userId().toString());
		tx.executeWithoutResult(status -> {
			accounts.changePassword(user.userId(), request.currentPassword(), request.newPassword());
			int revoked = sessions.revokeAllExcept(user.userId(), user.sessionId(),
					SessionRevocationReason.PASSWORD_CHANGED);
			audit.record(AuditRecord.of(user.userId(), AuditAction.PASSWORD_CHANGE, ENTITY_USER, user.userId())
				.withNewValue(Map.of("otherSessionsRevoked", revoked)));
		});
	}

	public CurrentUserResponse currentUser(AuthenticatedUser user) {
		UserAccount account = accounts.getAccount(user.userId());
		UserAuthorities authorities = userRoles.authoritiesOf(user.userId());
		return new CurrentUserResponse(account.id(), account.userCode(), account.email(), account.firstName(), account.lastName(),
				account.status().name(), authorities.roles(), authorities.permissions(), account.mustChangePassword(),
				accounts.isEmailVerified(user.userId()), demos.isDemo(user.userId()));
	}

	/** @param endedSessions the user's other sessions this sign-in ended, recorded with it */
	private AuthTokensResponse openSession(UUID userId, ClientInfo client, int endedSessions) {
		SessionService.OpenedSession session = sessions.open(userId, client);
		AuditRecord login = AuditRecord.of(userId, AuditAction.LOGIN, ENTITY_SESSION, session.sessionId());
		audit.record(endedSessions > 0 ? login.withNewValue(Map.of("otherSessionsEnded", endedSessions)) : login);
		UserAuthorities authorities = userRoles.authoritiesOf(userId);
		AccessTokenService.IssuedAccessToken access = accessTokens.issue(userId, session.sessionId(), authorities,
				accounts.getAccount(userId).mustChangePassword());
		return toResponse(access, session.refreshToken());
	}

	private static AuthTokensResponse toResponse(AccessTokenService.IssuedAccessToken access,
			SessionService.IssuedRefreshToken refresh) {
		return new AuthTokensResponse("Bearer", access.value(), access.expiresAt(), refresh.value(),
				refresh.expiresAt());
	}

	private static String keyOf(ClientInfo client) {
		return client.ipAddress() == null ? "unknown" : client.ipAddress();
	}

	private static FixedWindowRateLimiter limiter(AuthProperties.Limit limit, Clock clock) {
		return new FixedWindowRateLimiter(limit.requests(), limit.window(), clock);
	}

}
