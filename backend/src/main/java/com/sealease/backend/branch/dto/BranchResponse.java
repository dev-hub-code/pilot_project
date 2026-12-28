package com.sealease.backend.branch.dto;

import com.sealease.backend.branch.entity.Branch;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A branch, with how many branch employees and investors belong to it. */
public record BranchResponse(UUID id, String code, String name, String address, String city, String district, String state,
		String contactPhone, LocalDate openedOn, boolean headOffice, boolean active, Instant createdAt, long staff,
		long investors) {

	public static BranchResponse from(Branch b, long staff, long investors) {
		return new BranchResponse(b.getId(), b.getCode(), b.getName(), b.getAddress(), b.getCity(), b.getDistrict(),
				b.getState(), b.getContactPhone(), b.getOpenedOn(), b.isHeadOffice(), b.isActive(), b.getCreatedAt(), staff,
				investors);
	}

}
