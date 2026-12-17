package com.sealease.backend.auth.dto;

import java.time.Instant;

/** Whether an account signs in with an authenticator app, since when, and how many recovery codes it has left. */
public record MfaStatusResponse(boolean enabled, boolean required, Instant enrolledAt, long recoveryCodesLeft) {
}
