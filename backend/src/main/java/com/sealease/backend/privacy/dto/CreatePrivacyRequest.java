package com.sealease.backend.privacy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param correction the right values, for a CORRECTION only */
public record CreatePrivacyRequest(@NotNull PrivacyRequestType type, @Size(max = 2000) String details,
		@Valid Correction correction) {
}
