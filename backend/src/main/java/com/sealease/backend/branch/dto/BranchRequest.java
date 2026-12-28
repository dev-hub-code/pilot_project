package com.sealease.backend.branch.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** @param code short and unique, e.g. BR001 */
public record BranchRequest(
		@NotNull @Pattern(regexp = "^[A-Z0-9][A-Z0-9-]{1,19}$", message = "must be 2 to 20 capital letters, digits or hyphens") String code,
		@NotBlank @Size(max = 100) String name,
		@NotBlank @Size(max = 500) String address,
		@Size(max = 100) String city,
		@Size(max = 100) String district,
		@Size(max = 100) String state,
		@Pattern(regexp = "^[+0-9 ()-]{0,20}$", message = "must be a phone number") String contactPhone,
		LocalDate openedOn) {
}
