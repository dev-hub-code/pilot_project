package com.sealease.backend.privacy.dto;

public enum PrivacyRequestStatus {
	OPEN, COMPLETED, DECLINED,
	/** Taken back by the person, or settled by them (they agreed to the notice again). */
	CANCELLED
}
