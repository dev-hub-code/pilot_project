package com.sealease.backend.auth.mfa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

/** A code emailed to an investor who cannot use their authenticator. Only a hash of it is stored. */
@Entity
@Table(name = "mfa_email_codes")
public class MfaEmailCode {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.TIME)
	private UUID id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "code_hash", nullable = false, updatable = false, length = 64)
	private String codeHash;

	@Column(name = "failed_attempts", nullable = false)
	private int failedAttempts;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@Column(name = "used_at")
	private Instant usedAt;

	protected MfaEmailCode() {
	}

	MfaEmailCode(UUID userId, String codeHash, Instant createdAt, Instant expiresAt) {
		this.userId = userId;
		this.codeHash = codeHash;
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}

	boolean isUsableAt(Instant now) {
		return usedAt == null && now.isBefore(expiresAt);
	}

	boolean hasCodeHash(String hash) {
		return codeHash.equals(hash);
	}

	void markUsed(Instant now) {
		usedAt = now;
	}

	/** @return {@code true} if this wrong guess used up the last attempt (the code then stops working) */
	boolean registerFailedAttempt(int maxAttempts, Instant now) {
		failedAttempts++;
		if (failedAttempts >= maxAttempts) {
			usedAt = now;
			return true;
		}
		return false;
	}

}
