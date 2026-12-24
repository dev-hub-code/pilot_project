package com.sealease.backend.user.dto;

import com.sealease.backend.referral.dto.ReferralScheme;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Switches an investor between the online and network schemes; the reason is audited.
 *
 * @param signupsJoinNetwork for a network investor, whether people signing up with their code join the network too;
 *                           ignored for online
 * @param branchId           the branch of someone joining the network, null for the one they have, or Head Office
 */
public record ChangeInvestorTypeRequest(@NotNull ReferralScheme investorType, boolean signupsJoinNetwork, UUID branchId,
		@NotBlank @Size(max = 500) String reason) {
}
