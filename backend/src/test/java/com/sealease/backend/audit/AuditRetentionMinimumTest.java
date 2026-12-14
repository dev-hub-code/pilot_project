package com.sealease.backend.audit;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;

import org.junit.jupiter.api.Test;

/** India's DPDP Rules, 2025 (rule 6) require sign-in logs to be kept for a year: shorter settings are refused. */
class AuditRetentionMinimumTest {

	@Test
	void refusesToKeepSignInLogsForLessThanAYear() {
		assertThatThrownBy(() -> retentionOf(Duration.ofDays(30)))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at least 365 days");
		assertThatThrownBy(() -> retentionOf(Duration.ofDays(364))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void acceptsAYearOrMore() {
		assertThatCode(() -> retentionOf(Duration.ofDays(365))).doesNotThrowAnyException();
		assertThatCode(() -> retentionOf(Duration.ofDays(730))).doesNotThrowAnyException();
	}

	private static AuditRetention retentionOf(Duration keepFor) {
		return new AuditRetention(null, null, null, Clock.systemUTC(), keepFor, 100);
	}
}
