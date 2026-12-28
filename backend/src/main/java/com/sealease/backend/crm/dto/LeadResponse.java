package com.sealease.backend.crm.dto;

import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.crm.entity.Lead;
import com.sealease.backend.crm.entity.LeadInterest;
import com.sealease.backend.crm.entity.LeadSource;
import com.sealease.backend.crm.entity.LeadStage;

import java.time.Instant;
import java.util.UUID;

/**
 * @param userId   the registered account this lead became, if any
 * @param branchId the branch working on it; null is Head Office
 */
public record LeadResponse(
		UUID id,
		String reference,
		String firstName,
		String lastName,
		String email,
		/** In international (E.164) form. */
		String phone,
		/** The phone number's country; null for a number saved before countries were asked. */
		String phoneCountry,
		String country,
		LeadSource source,
		LeadInterest interest,
		MoneyResponse estimate,
		String message,
		LeadStage stage,
		String lostReason,
		UUID ownerId,
		String ownerName,
		UUID branchId,
		String branchName,
		UUID userId,
		MoneyResponse won,
		Instant nextFollowUpAt,
		Instant closedAt,
		Instant createdAt,
		Instant updatedAt) {

	public static LeadResponse of(Lead l, String ownerName, String branchName) {
		Lead.Contact c = l.contact();
		return new LeadResponse(l.getId(), l.getReference(), c.firstName(), c.lastName(), c.email(), c.phone(),
				c.phoneCountry(), c.country(), l.getSource(), c.interest(), c.estimate() == null ? null : MoneyResponse.from(c.estimate()),
				l.getMessage(), l.getStage(), l.getLostReason(), l.getOwnerId(), ownerName, l.getBranchId(),
				branchName, l.getUserId(),
				l.won() == null ? null : MoneyResponse.from(l.won()), l.getNextFollowUpAt(), l.getClosedAt(),
				l.getCreatedAt(), l.getUpdatedAt());
	}

}
