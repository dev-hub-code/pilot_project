package com.sealease.backend.auth.mfa;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserMfaRepository extends JpaRepository<UserMfa, UUID> {

	/** Locked, so two codes for the same step cannot both be accepted. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from UserMfa m where m.userId = :userId")
	Optional<UserMfa> findForUpdate(@Param("userId") UUID userId);

}
