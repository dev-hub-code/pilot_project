package com.sealease.backend.auth.mfa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

/**
 * The second step of a sign-in, issued once the password was right. Only a hash of its token is stored. When the
 * account has no authenticator yet it carries the new, encrypted secret the user is adding to their app; an investor
 * turning two-step sign-in on in their settings gets one of these too, which confirms the app but never signs in.
 */
@Entity
@Table(name = "mfa_challenges")
public class MfaChallenge {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.TIME)
	private UUID id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "token_hash", nullable = false, updatable = false, length = 64)
	private String tokenHash;

	@Column(name = "pending_secret_encrypted", updatable = false)
	private String pendingSecretEncrypted;

	@Column(name = "failed_attempts", nullable = false)
	private int failedAttempts;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "used_at")
	private Instant usedAt;

	protected MfaChallenge() {
	}

	MfaChallenge(UUID userId, String tokenHash, String pendingSecretEncrypted, Instant createdAt, Instant expiresAt) {
		this.userId = userId;
		this.tokenHash = tokenHash;
		this.pendingSecretEncrypted = pendingSecretEncrypted;
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}

	boolean isUsableAt(Instant now) {
		return usedAt == null && now.isBefore(expiresAt);
	}

	boolean isEnrollment() {
		return pendingSecretEncrypted != null;
	}

	/** Gives an emailed code time to arrive and be entered; never shortens the step. */
	void extendTo(Instant until) {
		if (until.isAfter(expiresAt)) {
			expiresAt = until;
		}
	}

	void markUsed(Instant now) {
		usedAt = now;
	}

	/** @return {@code true} if this wrong code used up the last attempt (the challenge then stops working) */
	boolean registerFailedAttempt(int maxAttempts, Instant now) {
		failedAttempts++;
		if (failedAttempts >= maxAttempts) {
			usedAt = now;
			return true;
		}
		return false;
	}

	UUID getUserId() {
		return userId;
	}

	String getPendingSecretEncrypted() {
		return pendingSecretEncrypted;
	}

	Instant getCreatedAt() {
		return createdAt;
	}

	Instant getExpiresAt() {
		return expiresAt;
	}

}
