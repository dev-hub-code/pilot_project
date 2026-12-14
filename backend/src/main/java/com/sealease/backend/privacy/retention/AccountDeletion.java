package com.sealease.backend.privacy.retention;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Where the deletion of an account stands. Everything is {@code null} when nobody asked for it.
 *
 * @param requestedAt        when the person asked for it, while nobody has answered
 * @param requestDueAt       when that has to be answered by
 * @param closedAt           when it was approved and the account closed
 * @param profileErasedAfter the last day the profile is kept; {@code null} without a retention period
 * @param recordsErasedAfter the earliest last day the records the law has us keep are kept
 * @param profileErasedAt    when the profile was deleted: the account can no longer be reopened
 * @param recordsErasedAt    when the records were
 */
public record AccountDeletion(Instant requestedAt, Instant requestDueAt, Instant closedAt, LocalDate profileErasedAfter,
		LocalDate recordsErasedAfter, Instant profileErasedAt, Instant recordsErasedAt) {
}
