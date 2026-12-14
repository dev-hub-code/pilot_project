package com.sealease.backend.privacy.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.fasterxml.jackson.annotation.JsonIgnore;

/** Who may use the person's rights over their data if they die or cannot (DPDP Act, 2023, section 14). */
public record Nominee(@NotBlank @Size(max = 200) String name, @NotBlank @Size(max = 100) String relationship,
		@Size(max = 30) String phone, @Email @Size(max = 254) String email) {

	public Nominee {
		phone = phone == null || phone.isBlank() ? null : phone.strip();
		email = email == null || email.isBlank() ? null : email.strip();
	}

	@JsonIgnore
	@AssertTrue(message = "Give a phone number or an email address")
	public boolean isReachable() {
		return phone != null || email != null;
	}

}
