package com.sealease.backend.privacy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param response the answer, which the person is shown */
public record ClosePrivacyRequest(@NotBlank(message = "Write the answer the person will see") @Size(max = 2000) String response) {
}
