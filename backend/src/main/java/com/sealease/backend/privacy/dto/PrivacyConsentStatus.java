package com.sealease.backend.privacy.dto;

import java.time.Instant;

/**
 * Whether a signed-in person still has to agree to the privacy notice.
 *
 * @param version     the notice in force; {@code null} until the first is published
 * @param agreed      they agreed to that version, or there is none to agree to
 * @param agreedAt    when; {@code null} if they have not
 * @param withdrawnAt when they withdrew their consent; {@code null} unless it is withdrawn now
 */
public record PrivacyConsentStatus(Integer version, boolean agreed, Instant agreedAt, Instant withdrawnAt) {
}
