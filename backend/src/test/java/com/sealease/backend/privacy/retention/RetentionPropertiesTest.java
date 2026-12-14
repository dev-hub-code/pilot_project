package com.sealease.backend.privacy.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Period;

import org.junit.jupiter.api.Test;

class RetentionPropertiesTest {

	@Test
	void noPeriodMayBeUnderAYear() {
		assertThatThrownBy(() -> new RetentionProperties(true, Period.ofDays(30), null, null, null))
			.hasMessageContaining("enquiries").hasMessageContaining("at least a year");
		assertThatThrownBy(() -> new RetentionProperties(true, null, null, null, Period.ofMonths(8)))
			.hasMessageContaining("records");
		assertThat(new RetentionProperties(true, Period.ofDays(365), Period.ofMonths(12), null, null).coversAccounts()).isFalse();
	}

	@Test
	void recordsAreKeptAtLeastAsLongAsTheProfile() {
		assertThatThrownBy(() -> new RetentionProperties(true, null, null, Period.ofYears(3), Period.ofYears(2)))
			.hasMessageContaining("shorter");
		assertThat(new RetentionProperties(false, null, Period.ofYears(1), Period.ofYears(2), Period.ofYears(8)).coversAccounts()).isTrue();
	}

	@Test
	void periodsReadAsWords() {
		assertThat(DataErasure.words(Period.ofYears(8))).isEqualTo("8 years");
		assertThat(DataErasure.words(Period.of(1, 6, 0))).isEqualTo("1 year 6 months");
		assertThat(DataErasure.words(null)).isNull();
	}

}
