package com.sealease.backend.earlyexit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** An investor asks to leave an investment early, saying why. */
public record EarlyExitRequest(@NotBlank @Size(max = 1000) String reason) {
}
