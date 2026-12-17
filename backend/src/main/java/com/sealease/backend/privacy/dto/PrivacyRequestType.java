package com.sealease.backend.privacy.dto;

/** What someone asks about their personal data. */
public enum PrivacyRequestType {
	/** Fix a detail they cannot change themselves: name, date of birth or nationality. */
	CORRECTION,
	DELETION,
	/** Created when they withdraw consent, for staff to act on what follows from it. */
	CONSENT_WITHDRAWAL,
	COMPLAINT
}
