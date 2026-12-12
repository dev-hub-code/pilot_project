package com.sealease.backend.auth.mfa;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface MfaRecoveryCodeRepository extends JpaRepository<MfaRecoveryCode, UUID> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from MfaRecoveryCode c where c.userId = :userId and c.codeHash = :hash and c.usedAt is null")
	Optional<MfaRecoveryCode> findUnused(@Param("userId") UUID userId, @Param("hash") String hash);

	@Query("select count(c) from MfaRecoveryCode c where c.userId = :userId and c.usedAt is null")
	long countUnused(@Param("userId") UUID userId);

	@Modifying
	@Query("delete from MfaRecoveryCode c where c.userId = :userId")
	int deleteByUserId(@Param("userId") UUID userId);

}
