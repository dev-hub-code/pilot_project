package com.sealease.backend.withdrawal.dto;

import com.sealease.backend.common.money.MoneyResponse;

import java.util.List;
import java.util.UUID;

/**
 * What initiating payment of a selection would do, changing nothing.
 *
 * @param eligible   those that can be paid; the amounts are theirs
 * @param gross      withdrawn; less {@code deductions} (charges and tax) it is {@code net}, what the bank pays out
 * @param blocked    those that cannot be paid now, and why
 * @param warnings   those that can be paid but should be checked first, and why
 */
public record InitiatePaymentPreview(List<UUID> eligible, MoneyResponse gross, MoneyResponse deductions,
		MoneyResponse net, List<Note> blocked, List<Note> warnings) {

	public record Note(UUID id, String reference, String reason) {
	}

}
