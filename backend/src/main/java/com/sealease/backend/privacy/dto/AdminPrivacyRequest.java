package com.sealease.backend.privacy.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * One request, as staff handle it.
 *
 * @param current the details on the account now, to compare a correction with
 * @param closedByName who answered; {@code null} while open or when the person took it back
 */
public record AdminPrivacyRequest(PrivacyRequestResponse request, UUID userId, String email, Current current, Ties ties,
		String closedByName) {

	public record Current(String firstName, String lastName, LocalDate dateOfBirth, String nationality, String kycStatus) {
	}

	/** What still binds the account, and so bears on deleting it or closing it. */
	public record Ties(long runningInvestments, long withdrawalsInProgress, boolean walletHasMoney) {
	}

}
