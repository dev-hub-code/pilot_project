package com.sealease.backend.privacy.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A deletion request that reached us outside the app, recorded by staff.
 *
 * @param receivedOn    the day it reached us, in India: the time to answer runs from then
 * @param identityCheck how staff made sure the account's owner was asking
 */
public record RecordDeletionRequest(@NotNull(message = "Choose how they asked") RequestChannel channel,
		@NotNull(message = "Enter the day they asked") LocalDate receivedOn,
		@NotBlank(message = "Say how you checked it was them") @Size(max = 1000) String identityCheck) {
}
