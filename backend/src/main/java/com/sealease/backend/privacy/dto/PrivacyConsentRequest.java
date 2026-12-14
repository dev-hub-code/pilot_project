package com.sealease.backend.privacy.dto;

import jakarta.validation.constraints.NotNull;

/** @param version the version of the privacy notice the person was shown and agreed to */
public record PrivacyConsentRequest(@NotNull Integer version) {
}
