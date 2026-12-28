package com.sealease.backend.branch.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.UUID;

/** An investor's time at a branch, for searches only: {@code InvestorBranchService} makes every change. */
@Entity
@Immutable
@Table(name = "investor_branches")
public class InvestorBranch {

	@Id
	private UUID id;

	@Column(name = "user_id")
	private UUID userId;

	@Column(name = "branch_id")
	private UUID branchId;

	/** Null while they belong there. */
	@Column(name = "to_at")
	private Instant toAt;

	protected InvestorBranch() {
	}

}
