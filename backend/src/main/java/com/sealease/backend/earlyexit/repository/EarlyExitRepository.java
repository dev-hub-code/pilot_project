package com.sealease.backend.earlyexit.repository;

import com.sealease.backend.earlyexit.entity.EarlyExit;
import com.sealease.backend.earlyexit.entity.EarlyExitStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EarlyExitRepository extends JpaRepository<EarlyExit, UUID> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select e from EarlyExit e where e.id = :id")
	Optional<EarlyExit> findByIdForUpdate(@Param("id") UUID id);

	Optional<EarlyExit> findByTicketId(UUID ticketId);

	List<EarlyExit> findByUserIdOrderByRequestedAtDesc(UUID userId);

	boolean existsByHoldingIdAndStatusIn(UUID holdingId, Collection<EarlyExitStatus> statuses);

}
