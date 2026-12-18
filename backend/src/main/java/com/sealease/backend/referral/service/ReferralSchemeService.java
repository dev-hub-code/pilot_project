package com.sealease.backend.referral.service;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.order.entity.OrderStatus;
import com.sealease.backend.referral.dto.ReferralScheme;
import com.sealease.backend.withdrawal.entity.WithdrawalStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Which referral scheme an investor is on. Network investors are listed in {@code network_investors}; everyone else is
 * on the online scheme. A network investor's setting decides whether the people who sign up with their code join the
 * network or the online scheme; those who join the network pass the same setting on.
 */
@Service
public class ReferralSchemeService {

	private static final String ENTITY = "REFERRAL";

	private final JdbcTemplate jdbc;
	private final AuditService audit;
	private final Clock clock;

	public ReferralSchemeService(JdbcTemplate jdbc, AuditService audit, Clock clock) {
		this.jdbc = jdbc;
		this.audit = audit;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public ReferralScheme schemeOf(UUID userId) {
		return setting(userId).isEmpty() ? ReferralScheme.ONLINE : ReferralScheme.NETWORK;
	}

	/** Which of these accounts are on the network scheme, in one query; the rest are online. */
	@Transactional(readOnly = true)
	public Set<UUID> networkInvestorsAmong(Collection<UUID> userIds) {
		if (userIds.isEmpty()) {
			return Set.of();
		}
		return new HashSet<>(jdbc.queryForList("SELECT user_id FROM network_investors WHERE user_id = ANY (?)",
				UUID.class, (Object) userIds.toArray(UUID[]::new)));
	}

	/** Whether people signing up with this investor's code join the network. False for online investors. */
	@Transactional(readOnly = true)
	public boolean signupsJoinNetwork(UUID userId) {
		return setting(userId).stream().findFirst().orElse(false);
	}

	/** Puts an account made by an administrator on the network scheme. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void enrol(UUID actorId, UUID userId, boolean signupsJoinNetwork) {
		insert(actorId, userId, signupsJoinNetwork);
		audit.record(AuditRecord.of(actorId, AuditAction.REFERRAL_NETWORK_JOINED, ENTITY, userId)
			.withNewValue(Map.of("signupsJoinNetwork", signupsJoinNetwork)));
	}

	/** A new account just linked to {@code referrerId}: joins the network if the referrer's setting says so. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void onLinked(UUID newUserId, UUID referrerId) {
		if (signupsJoinNetwork(referrerId)) {
			insert(null, newUserId, true);
			audit.record(AuditRecord.of(newUserId, AuditAction.REFERRAL_NETWORK_JOINED, ENTITY, newUserId)
				.withNewValue(Map.of("referrerId", referrerId.toString(), "signupsJoinNetwork", true)));
		}
	}

	/**
	 * An administrator switches an investor between the online and network schemes, or changes a network investor's
	 * signup setting. Refused while the investor has an order awaiting payment or a withdrawal in progress: how both
	 * are paid depends on the scheme. Holdings, balances, the downline and commission already paid stay as they are;
	 * from now on the investor earns, pays and is paid under the new scheme. The caller holds the account's lock.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void change(UUID actorId, UUID userId, ReferralScheme to, boolean signupsJoinNetwork, String reason) {
		List<Boolean> current = setting(userId);
		ReferralScheme from = current.isEmpty() ? ReferralScheme.ONLINE : ReferralScheme.NETWORK;
		boolean joinNetwork = to == ReferralScheme.NETWORK && signupsJoinNetwork;
		if (from == to && (to == ReferralScheme.ONLINE || current.get(0) == joinNetwork)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"This investor is already " + (to == ReferralScheme.ONLINE ? "an online" : "a network") + " investor");
		}
		if (from != to) {
			requireNothingInFlight(userId);
		}
		if (to == ReferralScheme.ONLINE) {
			jdbc.update("DELETE FROM network_investors WHERE user_id = ?", userId);
		}
		else if (from == ReferralScheme.NETWORK) {
			jdbc.update("UPDATE network_investors SET signups_join_network = ? WHERE user_id = ?", joinNetwork, userId);
		}
		else {
			insert(actorId, userId, joinNetwork);
		}
		Map<String, Object> before = new LinkedHashMap<>();
		before.put("investorType", from);
		if (from == ReferralScheme.NETWORK) {
			before.put("signupsJoinNetwork", current.get(0));
		}
		Map<String, Object> after = new LinkedHashMap<>();
		after.put("investorType", to);
		if (to == ReferralScheme.NETWORK) {
			after.put("signupsJoinNetwork", joinNetwork);
		}
		after.put("reason", reason);
		audit.record(AuditRecord.of(actorId, AuditAction.INVESTOR_TYPE_CHANGED, "USER", userId)
			.withOldValue(before)
			.withNewValue(after));
	}

	private void requireNothingInFlight(UUID userId) {
		Boolean pendingOrder = jdbc.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM orders WHERE user_id = ? AND status = ?)", Boolean.class, userId,
				OrderStatus.PENDING_PAYMENT.name());
		if (Boolean.TRUE.equals(pendingOrder)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"This investor has an order awaiting payment. Wait for it to be paid, or cancel it, first.");
		}
		Boolean openWithdrawal = jdbc.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM withdrawals WHERE user_id = ? AND status = ANY (?))", Boolean.class, userId,
				(Object) WithdrawalStatus.OPEN.stream().map(Enum::name).toArray(String[]::new));
		if (Boolean.TRUE.equals(openWithdrawal)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"This investor has a withdrawal in progress. Wait for it to be paid or rejected first.");
		}
	}

	private void insert(UUID actorId, UUID userId, boolean signupsJoinNetwork) {
		jdbc.update("""
				INSERT INTO network_investors (user_id, signups_join_network, created_by, created_at)
				VALUES (?, ?, ?, ?)
				ON CONFLICT DO NOTHING
				""", userId, signupsJoinNetwork, actorId, Timestamp.from(clock.instant()));
	}

	private List<Boolean> setting(UUID userId) {
		return jdbc.queryForList("SELECT signups_join_network FROM network_investors WHERE user_id = ?", Boolean.class,
				userId);
	}

}
