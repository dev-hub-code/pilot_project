package com.sealease.backend.privacy.breach;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

/**
 * A breach notice: the five things rule 7(1) of the DPDP Rules, 2025 has it tell each person affected.
 *
 * @param title        the email's subject
 * @param discoveredAt when the company became aware of it; the Data Protection Board's 72 hours run from here
 * @param whatHappened what happened, how far it went and when
 * @param consequences what it may mean for them
 * @param ourMeasures  what the company has done and is doing about it
 * @param yourSteps    what they can do to protect themselves
 * @param contact      who answers their questions, and how to reach them
 * @param chosenEmails for {@link BreachAudience#CHOSEN}: the email addresses, separated by lines, spaces or commas
 */
public record BreachNotice(@NotBlank @Size(max = 150) String title, @NotNull @PastOrPresent Instant discoveredAt,
		@NotBlank @Size(max = 4000) String whatHappened, @NotBlank @Size(max = 4000) String consequences,
		@NotBlank @Size(max = 4000) String ourMeasures, @NotBlank @Size(max = 4000) String yourSteps,
		@NotBlank @Size(max = 500) String contact, @NotNull BreachAudience audience,
		@Size(max = 500_000) String chosenEmails) {
}
