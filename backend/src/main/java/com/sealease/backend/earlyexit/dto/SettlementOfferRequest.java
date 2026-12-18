package com.sealease.backend.earlyexit.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Finance's settlement amount for an early exit, in the platform's currency; the note is shown to the investor. */
public record SettlementOfferRequest(
		@NotNull @DecimalMin(value = "1", message = "The settlement amount must be at least 1") @Digits(integer = 15, fraction = 2) BigDecimal amount,
		@Size(max = 1000) String note) {
}
