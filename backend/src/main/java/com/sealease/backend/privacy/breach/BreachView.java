package com.sealease.backend.privacy.breach;

import java.time.Instant;
import java.util.UUID;

/**
 * A breach notice, as staff handle it.
 *
 * @param boardDueAt when the detailed report to the Data Protection Board is due: 72 hours after discovery
 * @param recipients how many people it goes to (a draft: as of now) or went to
 * @param sent       how many of them have been emailed
 * @param failed     how many could not be, after several tries
 * @param sentAt     when sending started; {@code null} for a draft
 */
public record BreachView(UUID id, BreachNotice notice, Instant boardDueAt, int recipients, int sent, int failed,
		Instant createdAt, String createdByName, Instant sentAt, String sentByName) {
}
