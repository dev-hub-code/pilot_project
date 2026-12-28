package com.sealease.backend.user.dto;

import com.sealease.backend.branch.dto.BranchRef;
import com.sealease.backend.referral.dto.ReferralScheme;
import com.sealease.backend.user.entity.UserProfile;

import java.time.Instant;

/**
 * Staff view of an account. Bank and KYC details are deliberately absent: they are served by their
 * own endpoints behind dedicated permissions.
 */
public record AdminUserDetail(
		AdminUserSummary summary,
		ProfileResponse profile,
		String statusReason,
		Instant statusChangedAt) {

	public static AdminUserDetail from(UserProfile p, UserKind kind, ReferralScheme investorType, BranchRef branch) {
		return new AdminUserDetail(AdminUserSummary.from(p, kind, investorType, branch), ProfileResponse.from(p), p.getUser().getStatusReason(),
				p.getUser().getStatusChangedAt());
	}

	/** The same, with the mobile number masked, for a viewer who may not see it in full. */
	public AdminUserDetail withMaskedPhone() {
		return new AdminUserDetail(summary, profile.withMaskedPhone(), statusReason, statusChangedAt);
	}

}
