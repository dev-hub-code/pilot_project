package com.sealease.backend.privacy.dto;

import com.sealease.backend.terms.dto.TermsView;

/** @param notice the privacy notice in force; {@code null} until the first is published */
public record PublicPrivacyNotice(TermsView.Version notice) {
}
