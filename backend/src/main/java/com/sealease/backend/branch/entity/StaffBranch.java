package com.sealease.backend.branch.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.io.Serializable;
import java.util.UUID;

/** A branch an employee works at, for searches only: {@code StaffBranchService} makes every change. */
@Entity
@Immutable
@Table(name = "staff_branches")
@IdClass(StaffBranch.Key.class)
public class StaffBranch {

	public record Key(UUID userId, UUID branchId) implements Serializable {
	}

	@Id
	@Column(name = "user_id")
	private UUID userId;

	@Id
	@Column(name = "branch_id")
	private UUID branchId;

	protected StaffBranch() {
	}

}
