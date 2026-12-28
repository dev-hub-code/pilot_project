package com.sealease.backend.branch.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/** The complete set of branches the employee should work at afterwards. */
public record StaffBranchesRequest(@NotNull @Size(max = 200) Set<@NotNull UUID> branches) {
}
