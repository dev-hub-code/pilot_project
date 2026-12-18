package com.sealease.backend.earlyexit.dto;

import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.earlyexit.entity.EarlyExit;
import com.sealease.backend.earlyexit.entity.EarlyExitStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * An early exit request and where it stands.
 *
 * @param offer        the settlement finance offered; null until then
 * @param decisionNote why it was turned down, or the investor's note on declining
 * @param withdrawalId the withdrawal paying the settlement, once accepted
 */
public record EarlyExitResponse(UUID id, UUID holdingId, String productTitle, UUID ticketId, EarlyExitStatus status,
		String reason, Instant requestedAt, MoneyResponse offer, String offerNote, Instant offeredAt, Instant decidedAt,
		String decisionNote, UUID withdrawalId) {

	public static EarlyExitResponse from(EarlyExit e, String productTitle) {
		return new EarlyExitResponse(e.getId(), e.getHoldingId(), productTitle, e.getTicketId(), e.getStatus(),
				e.getReason(), e.getRequestedAt(), e.offer() == null ? null : MoneyResponse.from(e.offer()),
				e.getOfferNote(), e.getOfferedAt(), e.getDecidedAt(), e.getDecisionNote(), e.getWithdrawalId());
	}

}
