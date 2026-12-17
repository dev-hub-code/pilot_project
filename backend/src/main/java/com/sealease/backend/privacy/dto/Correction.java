package com.sealease.backend.privacy.dto;

import java.time.LocalDate;

import com.sealease.backend.common.validation.IsoCountry;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

/** The right values for details that are fixed once given; {@code null} where nothing is wrong. */
public record Correction(@Size(max = 100) String firstName, @Size(max = 100) String lastName, @Past LocalDate dateOfBirth,
		@IsoCountry String nationality) {

	/** Blank text counts as not given. */
	public Correction {
		firstName = blankToNull(firstName);
		lastName = blankToNull(lastName);
		nationality = blankToNull(nationality);
	}

	public boolean hasNothing() {
		return firstName == null && lastName == null && dateOfBirth == null && nationality == null;
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

}
