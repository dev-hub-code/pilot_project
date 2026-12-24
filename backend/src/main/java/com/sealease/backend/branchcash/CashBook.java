package com.sealease.backend.branchcash;

import com.sealease.backend.branchcash.BranchCash.Kind;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.money.MoneyProperties;
import com.sealease.backend.common.time.DisplayTimeZone;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/** The only place that writes branch cash books. Lines are added one after another, never changed. */
@Component
public class CashBook {

	private final JdbcTemplate jdbc;
	private final MoneyProperties money;
	private final DisplayTimeZone display;
	private final Clock clock;

	public CashBook(JdbcTemplate jdbc, MoneyProperties money, DisplayTimeZone display, Clock clock) {
		this.jdbc = jdbc;
		this.money = money;
		this.display = display;
		this.clock = clock;
	}

	/** Holds these branches' cash until the transaction ends, so two people never spend or promise the same notes. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void lock(UUID... branchIds) {
		UUID[] ids = Arrays.stream(branchIds).filter(Objects::nonNull).distinct().toArray(UUID[]::new);
		if (ids.length > 0) {
			jdbc.queryForList("SELECT id FROM branches WHERE id = ANY (?) ORDER BY id FOR NO KEY UPDATE", UUID.class, (Object) ids);
		}
	}

	/** What the branch holds; call {@link #lock} first when deciding anything on it. */
	@Transactional(readOnly = true)
	public Money onHand(UUID branchId) {
		return amount("""
				SELECT coalesce((SELECT balance_after FROM branch_cash_entries WHERE branch_id = ?
				                 ORDER BY seq DESC LIMIT 1), 0)""", branchId);
	}

	/** Approved to leave the branch, and still there. */
	@Transactional(readOnly = true)
	public Money reserved(UUID branchId) {
		return amount("SELECT coalesce(sum(amount), 0) FROM cash_movements WHERE from_branch_id = ? AND status = 'APPROVED'",
				branchId);
	}

	/** Approved for the branch or on its way, and not counted in yet. */
	@Transactional(readOnly = true)
	public Money arriving(UUID branchId) {
		return amount("""
				SELECT coalesce(sum(amount), 0) FROM cash_movements
				WHERE to_branch_id = ? AND status IN ('APPROVED', 'IN_TRANSIT', 'MISMATCH')""", branchId);
	}

	/** Adds a line to today's book. The caller holds the branch's {@link #lock}. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void add(UUID branchId, Kind kind, boolean cashIn, Money amount, String reference, String particulars,
			UUID movementId, UUID actorId) {
		Money before = onHand(branchId);
		if (!cashIn && amount.isGreaterThan(before)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"The branch has only " + before.display() + " in cash");
		}
		Money after = cashIn ? before.plus(amount) : before.minus(amount);
		jdbc.update("""
				INSERT INTO branch_cash_entries (branch_id, seq, day, kind, cash_in, amount, balance_after, currency, reference,
				                                 particulars, movement_id, created_by, created_at)
				VALUES (?, coalesce((SELECT max(seq) FROM branch_cash_entries WHERE branch_id = ?), 0) + 1, ?, ?, ?, ?, ?, ?, ?, ?,
				        ?, ?, ?)""", branchId, branchId, today(), kind.name(), cashIn, amount.amount(), after.amount(),
				amount.currency().getCurrencyCode(), reference, particulars, movementId, actorId,
				Timestamp.from(clock.instant()));
	}

	public LocalDate today() {
		return LocalDate.now(clock.withZone(display.zone()));
	}

	private Money amount(String sql, UUID branchId) {
		return Money.of(jdbc.queryForObject(sql, BigDecimal.class, branchId), money.defaultCurrency());
	}

}
