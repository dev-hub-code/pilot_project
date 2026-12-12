package com.sealease.backend.auth.mfa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

/** A one-time code for signing in without the authenticator. Only a keyed fingerprint of the code is stored. */
@Entity
@Table(name = "mfa_recovery_codes")
public class MfaRecoveryCode {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.TIME)
	private UUID id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "code_hash", nullable = false, updatable = false, length = 64)
	private String codeHash;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "used_at")
	private Instant usedAt;

	protected MfaRecoveryCode() {
	}

	MfaRecoveryCode(UUID userId, String codeHash, Instant createdAt) {
		this.userId = userId;
		this.codeHash = codeHash;
		this.createdAt = createdAt;
	}

	void markUsed(Instant now) {
		usedAt = now;
	}

}
