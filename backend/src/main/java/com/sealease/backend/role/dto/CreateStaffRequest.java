package com.sealease.backend.role.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/**
 * @param roles    at least one staff role; the creator must hold every permission they grant
 * @param branches the branches they work at; at least one with a branch role, none otherwise
 * @param managerId who they report to, if anyone
 */
public record CreateStaffRequest(
		@NotBlank @Email @Size(max = 254) String email,
		@NotBlank @Size(max = 100) String firstName,
		@NotBlank @Size(max = 100) String lastName,
		@NotEmpty @Size(max = 20) Set<@NotBlank String> roles,
		@Size(max = 200) Set<@NotNull UUID> branches,
		UUID managerId) {

	public CreateStaffRequest {
		branches = branches == null ? Set.of() : branches;
	}

}
