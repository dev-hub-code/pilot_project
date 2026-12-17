package com.sealease.backend.privacy.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One request, as its owner sees it.
 *
 * @param correction the right values; {@code null} for other requests, and once a correction is closed
 * @param dueAt      when it must be answered by
 * @param response   what staff answered
 * @param channel    how it reached us, when staff recorded it; {@code null} if made in the app
 */
public record PrivacyRequestResponse(UUID id, PrivacyRequestType type, PrivacyRequestStatus status, String details,
		Correction correction, Instant createdAt, Instant dueAt, Instant closedAt, String response,
		RequestChannel channel) {
}
