package com.sealease.backend.privacy.retention;

import java.time.LocalDate;
import java.time.Period;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How long personal data is kept ({@code app.privacy.retention}). A period left out means that data is never deleted.
 * None may be shorter than a year: the DPDP Rules, 2025 (rule 8(3)) have data kept at least that long.
 *
 * @param enabled   whether data past its period is really deleted; while {@code false}, staff see what would be
 * @param enquiries website and CRM enquiries that led to no account, from the last contact
 * @param support   support conversations, from when the request was closed
 * @param account   the profile of an account closed at its owner's request, from its closing
 * @param records   its identity documents, bank details, invoices and agreements, from its closing or the end of its
 *                  last investment or payment, whichever is later
 */
@ConfigurationProperties(prefix = "app.privacy.retention")
public record RetentionProperties(@DefaultValue("false") boolean enabled, Period enquiries, Period support, Period account,
		Period records) {

	private static final LocalDate ANY_DAY = LocalDate.of(2001, 1, 1);

	public RetentionProperties {
		requireYear(enquiries, "enquiries");
		requireYear(support, "support");
		requireYear(account, "account");
		requireYear(records, "records");
		if (account != null && records != null && ANY_DAY.plus(records).isBefore(ANY_DAY.plus(account))) {
			throw new IllegalArgumentException("app.privacy.retention.records must not be shorter than .account");
		}
	}

	/** Whether an account can be closed for deletion: everything it holds then has a date it is deleted on. */
	public boolean coversAccounts() {
		return account != null && records != null && support != null;
	}

	private static void requireYear(Period period, String name) {
		if (period != null && ANY_DAY.plus(period).isBefore(ANY_DAY.plusYears(1))) {
			throw new IllegalArgumentException("app.privacy.retention." + name
					+ " must be at least a year (DPDP Rules, 2025, rule 8(3)); it is " + period);
		}
	}

}
