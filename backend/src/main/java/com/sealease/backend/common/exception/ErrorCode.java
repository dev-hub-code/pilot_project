package com.sealease.backend.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Platform-wide error codes. The {@code code} string in {@link com.sealease.backend.common.api.ApiError}
 * is the enum name, which clients may rely on; HTTP status is derived from it.
 */
public enum ErrorCode {

	INVALID_REQUEST(HttpStatus.BAD_REQUEST),
	VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
	MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED),
	INVALID_TOKEN(HttpStatus.UNAUTHORIZED),
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
	INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED),
	TEMPORARY_PASSWORD_EXPIRED(HttpStatus.UNAUTHORIZED),
	ACCOUNT_LOCKED(HttpStatus.LOCKED),
	/** The authenticator or recovery code at the second step of a sign-in was wrong. */
	MFA_CODE_INVALID(HttpStatus.UNAUTHORIZED),
	/** The second step of a sign-in expired or used up its attempts: sign in again. */
	MFA_CHALLENGE_EXPIRED(HttpStatus.UNAUTHORIZED),
	ACCOUNT_DISABLED(HttpStatus.FORBIDDEN),
	EMAIL_NOT_VERIFIED(HttpStatus.FORBIDDEN),
	INVALID_VERIFICATION_TOKEN(HttpStatus.BAD_REQUEST),
	INVALID_VERIFICATION_CODE(HttpStatus.BAD_REQUEST),
	INVALID_RESET_CODE(HttpStatus.BAD_REQUEST),
	FORBIDDEN(HttpStatus.FORBIDDEN),
	PASSWORD_CHANGE_REQUIRED(HttpStatus.FORBIDDEN),
	NOT_FOUND(HttpStatus.NOT_FOUND),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
	CONFLICT(HttpStatus.CONFLICT),
	CONCURRENT_MODIFICATION(HttpStatus.CONFLICT),
	EMAIL_ALREADY_REGISTERED(HttpStatus.CONFLICT),
	EMAIL_NOT_REGISTERED(HttpStatus.NOT_FOUND),
	NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE),
	UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
	BUSINESS_RULE_VIOLATION(HttpStatus.UNPROCESSABLE_CONTENT),
	TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS),
	INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

	private final HttpStatus status;

	ErrorCode(HttpStatus status) {
		this.status = status;
	}

	public HttpStatus status() {
		return status;
	}

}
