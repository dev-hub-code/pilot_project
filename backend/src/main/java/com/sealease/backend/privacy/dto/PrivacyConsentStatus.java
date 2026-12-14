package com.sealease.backend.privacy.dto;

/**
 * Whether a signed-in person still has to agree to the privacy notice.
 *
 * @param version the notice in force; {@code null} until the first is published
 * @param agreed  they agreed to that version, or there is none to agree to
 */
public record PrivacyConsentStatus(Integer version, boolean agreed) {
}
