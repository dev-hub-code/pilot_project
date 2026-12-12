package com.sealease.backend.auth.mfa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** An account's authenticator: the encrypted TOTP secret, and the last time step a code was accepted for. */
@Entity
@Table(name = "user_mfa")
public class UserMfa {

	@Id
	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "secret_encrypted", nullable = false, updatable = false)
	private String secretEncrypted;

	@Column(name = "enrolled_at", nullable = false, updatable = false)
	private Instant enrolledAt;

	@Column(name = "last_used_step")
	private Long lastUsedStep;

	protected UserMfa() {
	}

	UserMfa(UUID userId, String secretEncrypted, Instant enrolledAt, long firstUsedStep) {
		this.userId = userId;
		this.secretEncrypted = secretEncrypted;
		this.enrolledAt = enrolledAt;
		this.lastUsedStep = firstUsedStep;
	}

	String getSecretEncrypted() {
		return secretEncrypted;
	}

	Long getLastUsedStep() {
		return lastUsedStep;
	}

	void markUsed(long step) {
		lastUsedStep = step;
	}

	public Instant getEnrolledAt() {
		return enrolledAt;
	}

}
