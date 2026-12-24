package com.sealease.backend.withdrawal.dto;

import jakarta.validation.constraints.Size;

/** What the reviewer wants the approver to know; optional, and never shown to the investor. */
public record WithdrawalForwardRequest(@Size(max = 1000) String note) {
}
