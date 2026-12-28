package com.sealease.backend.withdrawal.dto;

import com.sealease.backend.common.money.MoneyResponse;

import java.util.List;
import java.util.UUID;

/**
 * What a bank sheet uploaded back does to its batch: shown as a preview first, then done as a whole. A sheet with any
 * problem changes nothing.
 *
 * @param paid      withdrawals it marks paid
 * @param paidTotal what those paid out
 * @param failed    withdrawals it marks failed: held, with a support ticket
 * @param unchanged rows without a status, or already recorded with the same result
 * @param rows      the withdrawals it changes
 * @param problems  rows to correct before anything can be recorded
 */
public record BatchResults(int paid, MoneyResponse paidTotal, int failed, MoneyResponse failedTotal, int unchanged,
		List<Row> rows, List<Problem> problems) {

	/** @param detail the bank reference (UTR) of a paid row, or why a failed one was not paid */
	public record Row(UUID withdrawalId, String reference, String name, MoneyResponse amount, boolean paid, String detail) {
	}

	/** @param row the row number as Excel shows it */
	public record Problem(int row, String reference, String message) {
	}

}
