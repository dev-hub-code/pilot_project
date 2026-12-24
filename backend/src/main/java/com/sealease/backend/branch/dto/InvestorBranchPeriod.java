package com.sealease.backend.branch.dto;

import java.time.Instant;

/**
 * An investor's time at one branch.
 *
 * @param to         null while they belong there
 * @param assignedBy null when nobody chose it
 */
public record InvestorBranchPeriod(String branch, Instant from, Instant to, String assignedBy, String reason) {
}
