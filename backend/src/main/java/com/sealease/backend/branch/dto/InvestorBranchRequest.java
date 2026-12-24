package com.sealease.backend.branch.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** The branch the investor should belong to; the reason is kept in their branch history. */
public record InvestorBranchRequest(@NotNull UUID branchId, @NotBlank @Size(max = 500) String reason) {
}
