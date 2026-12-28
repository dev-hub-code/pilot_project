package com.sealease.backend.branch.repository;

import com.sealease.backend.branch.entity.Branch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BranchRepository extends JpaRepository<Branch, UUID> {

	List<Branch> findAllByOrderByHeadOfficeDescActiveDescNameAsc();

	Optional<Branch> findByHeadOfficeTrue();

	boolean existsByCode(String code);

	boolean existsByCodeAndIdNot(String code, UUID id);

	boolean existsByNameIgnoreCase(String name);

	boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

}
