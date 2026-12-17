package com.sealease.backend.auth.controller;

import com.sealease.backend.auth.dto.AcceptInvitationRequest;
import com.sealease.backend.auth.dto.AuthTokensResponse;
import com.sealease.backend.auth.dto.InvitationDetails;
import com.sealease.backend.auth.dto.InvitationTokenRequest;
import com.sealease.backend.auth.dto.ChangePasswordRequest;
import com.sealease.backend.auth.dto.ForgotPasswordRequest;
import com.sealease.backend.auth.dto.CurrentUserResponse;
import com.sealease.backend.auth.dto.LoginRequest;
import com.sealease.backend.auth.dto.MfaChallengeResponse;
import com.sealease.backend.auth.dto.MfaDisableRequest;
import com.sealease.backend.auth.dto.MfaEnrollRequest;
import com.sealease.backend.auth.dto.MfaRecoveryCodesResponse;
import com.sealease.backend.auth.dto.MfaResetCodeRequest;
import com.sealease.backend.auth.dto.MfaSignInResponse;
import com.sealease.backend.auth.dto.MfaStatusResponse;
import com.sealease.backend.auth.dto.MfaVerifyRequest;
import com.sealease.backend.auth.dto.RefreshTokenRequest;
import com.sealease.backend.auth.dto.RegisterRequest;
import com.sealease.backend.auth.dto.RegistrationResponse;
import com.sealease.backend.auth.dto.ResendVerificationRequest;
import com.sealease.backend.auth.dto.ResetPasswordRequest;
import com.sealease.backend.auth.dto.VerifyEmailCodeRequest;
import com.sealease.backend.auth.dto.VerifyEmailRequest;
import com.sealease.backend.auth.mfa.MfaService;
import com.sealease.backend.auth.service.AuthService;
import com.sealease.backend.auth.service.InvestorInvitationService;
import com.sealease.backend.auth.service.PasswordResetService;
import com.sealease.backend.common.web.ClientInfo;
import com.sealease.backend.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthService authService;
	private final PasswordResetService passwordReset;
	private final InvestorInvitationService invitations;
	private final MfaService mfa;

	public AuthController(AuthService authService, PasswordResetService passwordReset,
			InvestorInvitationService invitations, MfaService mfa) {
		this.authService = authService;
		this.passwordReset = passwordReset;
		this.invitations = invitations;
		this.mfa = mfa;
	}

	/** 201 with tokens, or 202 with {@link RegistrationResponse} when the email address must be confirmed first. */
	@PostMapping("/register")
	public ResponseEntity<Object> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
		Object result = authService.register(request, ClientInfo.from(http));
		return ResponseEntity.status(result instanceof RegistrationResponse ? HttpStatus.ACCEPTED : HttpStatus.CREATED)
			.body(result);
	}

	/** The invited address and name for an invitation link; 400 when the link no longer works. */
	@PostMapping("/invitations/lookup")
	public InvitationDetails invitation(@Valid @RequestBody InvitationTokenRequest request) {
		return invitations.details(request.token());
	}

	/** Opens the invited network investor account and signs the client in. */
	@PostMapping("/invitations/accept")
	@ResponseStatus(HttpStatus.CREATED)
	public AuthTokensResponse acceptInvitation(@Valid @RequestBody AcceptInvitationRequest request,
			HttpServletRequest http) {
		return authService.acceptInvitation(request, ClientInfo.from(http));
	}

	@PostMapping("/verify-email")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
		authService.verifyEmail(request.token());
	}

	/** The alternative to the link: the 6-digit code from the same email. */
	@PostMapping("/verify-email/code")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void verifyEmailCode(@Valid @RequestBody VerifyEmailCodeRequest request, HttpServletRequest http) {
		authService.verifyEmailCode(request.email(), request.code(), ClientInfo.from(http));
	}

	/** Always 202, whether or not the address belongs to an unverified account. */
	@PostMapping("/verify-email/resend")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void resendVerificationEmail(@Valid @RequestBody ResendVerificationRequest request, HttpServletRequest http) {
		authService.resendVerificationEmail(request.email(), ClientInfo.from(http));
	}

	/** 200 with tokens, or 202 with {@link MfaChallengeResponse} when a code from the authenticator app is needed. */
	@PostMapping("/login")
	public ResponseEntity<Object> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
		Object result = authService.login(request, ClientInfo.from(http));
		return ResponseEntity.status(result instanceof MfaChallengeResponse ? HttpStatus.ACCEPTED : HttpStatus.OK)
			.cacheControl(CacheControl.noStore())
			.body(result);
	}

	/** The second step of a sign-in: an authenticator or recovery code for the challenge login returned. */
	@PostMapping("/mfa/verify")
	public ResponseEntity<MfaSignInResponse> verifyMfa(@Valid @RequestBody MfaVerifyRequest request,
			HttpServletRequest http) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(authService.completeMfa(request, ClientInfo.from(http)));
	}

	/** An investor who cannot use their authenticator asks, at the second step of a sign-in, for an emailed code. */
	@PostMapping("/mfa/reset/request")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void requestMfaReset(@Valid @RequestBody MfaResetCodeRequest request, HttpServletRequest http) {
		authService.requestMfaReset(request.mfaToken(), ClientInfo.from(http));
	}

	/** Turns two-step sign-in off with the emailed code, and signs in. */
	@PostMapping("/mfa/reset/confirm")
	public ResponseEntity<AuthTokensResponse> confirmMfaReset(@Valid @RequestBody MfaVerifyRequest request,
			HttpServletRequest http) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(authService.completeMfaReset(request, ClientInfo.from(http)));
	}

	/** An investor starts turning two-step sign-in on: the secret to add to their authenticator app. */
	@PostMapping("/mfa/enroll")
	public ResponseEntity<MfaChallengeResponse> enrollMfa(AuthenticatedUser user,
			@Valid @RequestBody MfaEnrollRequest request) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(authService.beginMfaEnrollment(user, request.password()));
	}

	/** Turns it on with the app's first code, and returns the recovery codes. */
	@PostMapping("/mfa/enroll/confirm")
	public ResponseEntity<MfaRecoveryCodesResponse> confirmMfaEnrollment(AuthenticatedUser user,
			@Valid @RequestBody MfaVerifyRequest request) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(authService.confirmMfaEnrollment(user, request));
	}

	/** Emails a signed-in investor who lost their authenticator a code to turn two-step sign-in off with. */
	@PostMapping("/mfa/email-code")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void emailMfaCode(AuthenticatedUser user) {
		authService.emailMfaCode(user);
	}

	@PostMapping("/mfa/disable")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void disableMfa(AuthenticatedUser user, @Valid @RequestBody MfaDisableRequest request) {
		authService.disableMfa(user, request);
	}

	/** The signed-in user's own multi-factor sign-in: on or off, and recovery codes left. */
	@GetMapping("/mfa")
	public MfaStatusResponse mfaStatus(AuthenticatedUser user) {
		return mfa.status(user.userId());
	}

	@PostMapping("/refresh")
	public AuthTokensResponse refresh(@Valid @RequestBody RefreshTokenRequest request, HttpServletRequest http) {
		return authService.refresh(request.refreshToken(), ClientInfo.from(http));
	}

	/** Public so that a client holding only a refresh token (expired access token) can still sign out. */
	/** Forgot password: emails a reset code. 404 when no account uses the address, 403 when it is not active. */
	@PostMapping("/password-reset/request")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public void requestPasswordReset(@Valid @RequestBody ForgotPasswordRequest request, HttpServletRequest http) {
		passwordReset.request(request.email(), ClientInfo.from(http));
	}

	/** Sets a new password with the emailed code; every session of the account is signed out. */
	@PostMapping("/password-reset/confirm")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void resetPassword(@Valid @RequestBody ResetPasswordRequest request, HttpServletRequest http) {
		passwordReset.reset(request.email(), request.code(), request.newPassword(), ClientInfo.from(http));
	}

	@PostMapping("/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void logout(@Valid @RequestBody RefreshTokenRequest request) {
		authService.logout(request.refreshToken());
	}

	@PostMapping("/logout-all")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void logoutAll(AuthenticatedUser user) {
		authService.logoutAll(user);
	}

	@PostMapping("/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void changePassword(AuthenticatedUser user, @Valid @RequestBody ChangePasswordRequest request) {
		authService.changePassword(user, request);
	}

	@GetMapping("/me")
	public CurrentUserResponse me(AuthenticatedUser user) {
		return authService.currentUser(user);
	}

}
