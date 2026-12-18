package com.sealease.backend.earlyexit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The investor accepts the settlement, confirming with their password. */
public record AcceptSettlementRequest(@NotBlank @Size(max = 200) String password) {
}
