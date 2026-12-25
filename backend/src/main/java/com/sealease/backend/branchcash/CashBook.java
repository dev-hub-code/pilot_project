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
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** The only place that writes branch cash books. Lines are added one after another, never changed. */
@Component
public class CashBook {

	static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

	/** Of a branch b, the day after its last closing, or its first day with cash; null while it never had any. */
	private static final String NEXT = """
			coalesce((SELECT max(c.day) + 1 FROM branch_day_closings c WHERE c.branch_id = b.id AND c.status <> 'REOPENED'),
			         (SELECT min(e.day) FROM branch_cash_entries e WHERE e.branch_id = b.id))""";

	/**
	 * Of a branch b, with today as its parameter: an earlier day is not closed. From its first cash on, an active branch
	 * closes every day, also those without cash; an inactive one only while cash moved since its last closing.
	 */
	public static final String OVERDUE = NEXT + " < ? AND (b.active OR EXISTS (SELECT 1 FROM branch_cash_entries e "
			+ "WHERE e.branch_id = b.id AND e.day >= " + NEXT + "))";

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

	/** What the branch still has to hand to investors: approved cash payouts, and cash to give back. */
	@Transactional(readOnly = true)
	public Money owed(UUID branchId) {
		return amount("""
				SELECT coalesce((SELECT sum(w.net_amount) FROM withdrawals w
				                 WHERE w.payout_branch_id = branch.id AND w.status IN ('APPROVED', 'BATCHED', 'PROCESSING')), 0)
				     + coalesce((SELECT sum(p.amount) FROM payments p
				                 WHERE p.cash_branch_id = branch.id AND p.status = 'REFUND_REQUIRED'), 0)
				FROM branches branch WHERE branch.id = ?""", branchId);
	}

	/** Approved for the branch or on its way, and not counted in yet. */
	@Transactional(readOnly = true)
	public Money arriving(UUID branchId) {
		return amount("""
				SELECT coalesce(sum(amount), 0) FROM cash_movements
				WHERE to_branch_id = ? AND status IN ('APPROVED', 'IN_TRANSIT', 'MISMATCH')""", branchId);
	}

	/** The last day the branch closed; null when it never has. */
	@Transactional(readOnly = true)
	public LocalDate lastClosed(UUID branchId) {
		return jdbc.queryForObject("SELECT max(day) FROM branch_day_closings WHERE branch_id = ? AND status <> 'REOPENED'",
				LocalDate.class, branchId);
	}

	/** The first day before today that is not closed; null when there is none. See {@link #OVERDUE}. */
	@Transactional(readOnly = true)
	public LocalDate overdue(UUID branchId) {
		return jdbc.queryForList("SELECT " + NEXT + " FROM branches b WHERE b.id = ? AND " + OVERDUE, LocalDate.class, branchId, today())
			.stream().findFirst().orElse(null);
	}

	/** The day to close next: one that is overdue, else today; null once today is closed. */
	@Transactional(readOnly = true)
	public LocalDate closable(UUID branchId) {
		LocalDate overdue = overdue(branchId);
		LocalDate last = lastClosed(branchId);
		return overdue != null ? overdue : last == null || last.isBefore(today()) ? today() : null;
	}

	/** Counted differences nobody has settled yet, below zero when cash is missing. */
	@Transactional(readOnly = true)
	public Money unsettled(UUID branchId) {
		return amount("SELECT coalesce(sum(difference), 0) FROM branch_day_closings WHERE branch_id = ? AND status = 'SUBMITTED'",
				branchId);
	}

	/**
	 * What the branch can really hand over: the book, less cash counted as missing that nobody has settled yet. Extra cash
	 * found counts only once Head Office has settled it. Call {@link #lock} first when deciding anything on it.
	 */
	@Transactional(readOnly = true)
	public Money usable(UUID branchId) {
		Money unsettled = unsettled(branchId);
		Money onHand = onHand(branchId);
		return unsettled.isNegative() ? onHand.plus(unsettled) : onHand;
	}

	/** Cash that is really there and not promised to leave: what the desk can hand to an investor. */
	@Transactional(readOnly = true)
	public Money available(UUID branchId) {
		return usable(branchId).minus(reserved(branchId));
	}

	/** Adds a line to today's book, for a movement or for cash of an investor. The caller holds the {@link #lock}. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void add(UUID branchId, Kind kind, boolean cashIn, Money amount, String reference, String particulars,
			UUID sourceId, UUID actorId) {
		LocalDate last = lastClosed(branchId);
		if (last != null && !last.isBefore(today())) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"The branch has closed its cash book for today. Head Office can reopen it");
		}
		LocalDate overdue = overdue(branchId);
		if (overdue != null) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"The branch must first close its cash book for " + DAY.format(overdue));
		}
		if (!cashIn) {
			Money usable = usable(branchId);
			if (amount.isGreaterThan(usable)) {
				throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "The branch has only " + usable.display()
						+ " in cash" + (usable.equals(onHand(branchId)) ? "" : ", less what was counted as missing"));
			}
		}
		insert(branchId, today(), kind, cashIn, amount, reference, particulars, sourceId, actorId);
	}

	/** Books the correction for a counted difference on the first day still open, which may be tomorrow or an earlier day. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void settle(UUID branchId, boolean cashIn, Money amount, String reference, String particulars, UUID movementId,
			UUID actorId) {
		insert(branchId, lastClosed(branchId).plusDays(1), Kind.ADJUSTMENT, cashIn, amount, reference, particulars, movementId, actorId);
	}

	private void insert(UUID branchId, LocalDate day, Kind kind, boolean cashIn, Money amount, String reference, String particulars,
			UUID sourceId, UUID actorId) {
		Money before = onHand(branchId);
		if (!cashIn && amount.isGreaterThan(before)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"The branch has only " + before.display() + " in cash");
		}
		Money after = cashIn ? before.plus(amount) : before.minus(amount);
		jdbc.update("""
				INSERT INTO branch_cash_entries (branch_id, seq, day, kind, cash_in, amount, balance_after, currency, reference,
				                                 particulars, %s, created_by, created_at)
				VALUES (?, coalesce((SELECT max(seq) FROM branch_cash_entries WHERE branch_id = ?), 0) + 1, ?, ?, ?, ?, ?, ?, ?, ?,
				        ?, ?, ?)""".formatted(kind.isInvestorCash() ? "investor_cash_id" : "movement_id"), branchId, branchId,
				day, kind.name(), cashIn, amount.amount(), after.amount(), amount.currency().getCurrencyCode(), reference, particulars, sourceId, actorId,
				Timestamp.from(clock.instant()));
	}

	public LocalDate today() {
		return LocalDate.now(clock.withZone(display.zone()));
	}

	private Money amount(String sql, UUID branchId) {
		return Money.of(jdbc.queryForObject(sql, BigDecimal.class, branchId), money.defaultCurrency());
	}

}
