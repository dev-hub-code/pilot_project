package com.sealease.backend.auth.mfa;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface MfaChallengeRepository extends JpaRepository<MfaChallenge, UUID> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from MfaChallenge c where c.tokenHash = :hash")
	Optional<MfaChallenge> findByTokenHashForUpdate(@Param("hash") String hash);

	/** Retires the account's open challenges: a new sign-in or a reset makes them worthless. */
	@Modifying
	@Query("update MfaChallenge c set c.usedAt = :now where c.userId = :userId and c.usedAt is null")
	int retireOpen(@Param("userId") UUID userId, @Param("now") Instant now);

}
