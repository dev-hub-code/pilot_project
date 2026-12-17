package com.sealease.backend.privacy.dto;

import java.util.List;

/** The signed-in person's privacy page. {@code nominee} is {@code null} when none is named. */
public record PrivacyOverview(PrivacyConsentStatus consent, List<PrivacyRequestResponse> requests, Nominee nominee) {
}
