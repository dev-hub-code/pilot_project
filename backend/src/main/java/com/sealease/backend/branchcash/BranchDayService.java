package com.sealease.backend.branchcash;

import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.money.MoneyProperties;
import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.security.AuthenticatedUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Every branch's day side by side, limited to the branches the viewer sees. */
@Service
public class BranchDayService {

	public enum DayStatus {
		/** Nothing to close: the branch never had cash by then, or is inactive and none moved. */
		NO_CASH,
		/** Still to be counted and closed. */
		OPEN,
		/** Counted, with a difference nobody has settled. */
		MISMATCH,
		CLOSED
	}

	/**
	 * @param received  from investors, that day
	 * @param paid      to investors, that day, cash handed back included
	 * @param balance   in the branch at the end of the day
	 * @param toApprove taken from investors and waiting for Head Office now, whichever day is shown
	 * @param toDeliver approved for investors and not collected now
	 * @param unsettled counted differences nobody settled yet, below zero when cash is missing
	 */
	public record Day(UUID branchId, String branch, String state, MoneyResponse received, MoneyResponse paid,
			MoneyResponse expenses, MoneyResponse balance, DayStatus status, MoneyResponse toApprove, MoneyResponse toDeliver,
			MoneyResponse unsettled) {
	}

	/** @param total the same figures added up; its branch, state and status say nothing */
	public record Days(LocalDate day, LocalDate today, List<Day> branches, Day total) {
	}

	private static final String[] AMOUNTS = { "received", "paid", "expenses", "balance", "to_approve", "to_deliver", "unsettled" };

	private final JdbcTemplate jdbc;
	private final CashBook book;
	private final BranchAccess access;
	private final MoneyProperties money;

	public BranchDayService(JdbcTemplate jdbc, CashBook book, BranchAccess access, MoneyProperties money) {
		this.jdbc = jdbc;
		this.book = book;
		this.access = access;
		this.money = money;
	}

	/** @param chosen null, or a day to come, means today */
	@Transactional(readOnly = true)
	public Days days(AuthenticatedUser viewer, LocalDate chosen) {
		LocalDate today = book.today();
		LocalDate day = chosen == null || chosen.isAfter(today) ? today : chosen;
		Set<UUID> limit = access.limitOf(viewer);
		// The correction of a difference counted today is booked on tomorrow, and is in today's cash already.
		List<Object> args = new ArrayList<>(List.of(day.equals(today) ? day.plusDays(1) : day, day, day, day));
		String where = "";
		if (limit != null) {
			where = " WHERE b.id = ANY (?)";
			args.add(limit.toArray(UUID[]::new));
		}
		Money[] sums = new Money[AMOUNTS.length];
		java.util.Arrays.fill(sums, Money.of(BigDecimal.ZERO, money.defaultCurrency()));
		List<Day> branches = jdbc.query("""
				SELECT b.id, b.name, b.state, e.received, e.paid, e.expenses, e.to_close, c.id AS closing_id,
				       c.status = 'SUBMITTED' AND c.difference <> 0 AS mismatch,
				       coalesce((SELECT balance_after FROM branch_cash_entries l WHERE l.branch_id = b.id AND l.day <= ?
				                 ORDER BY seq DESC LIMIT 1), 0) AS balance,
				       coalesce((SELECT sum(p.amount) FROM payments p WHERE p.cash_branch_id = b.id AND p.status = 'PENDING'), 0) AS to_approve,
				       coalesce((SELECT sum(w.net_amount) FROM withdrawals w
				                 JOIN investor_branches ib ON ib.user_id = w.user_id AND ib.to_at IS NULL
				                 WHERE ib.branch_id = b.id AND w.payout_method = 'OFFICE_CASH'
				                   AND w.status IN ('APPROVED', 'BATCHED', 'PROCESSING')), 0) AS to_deliver,
				       coalesce((SELECT sum(difference) FROM branch_day_closings u WHERE u.branch_id = b.id AND u.status = 'SUBMITTED'), 0) AS unsettled
				FROM branches b
				LEFT JOIN branch_day_closings c ON c.branch_id = b.id AND c.day = ? AND c.status <> 'REOPENED'
				CROSS JOIN LATERAL (
				    SELECT count(*) > 0 OR (b.active AND EXISTS (SELECT 1 FROM branch_cash_entries f WHERE f.branch_id = b.id
				                                                 AND f.day <= ?)) AS to_close, coalesce(sum(amount) FILTER (WHERE kind = 'INVESTOR_IN'), 0) AS received,
				           coalesce(sum(amount) FILTER (WHERE kind IN ('INVESTOR_OUT', 'INVESTOR_REFUND')), 0) AS paid,
				           coalesce(sum(amount) FILTER (WHERE kind = 'EXPENSE'), 0) AS expenses
				    FROM branch_cash_entries WHERE branch_id = b.id AND day = ?) e""" + where
				+ " ORDER BY b.head_office DESC, b.active DESC, b.name", (rs, i) -> {
			MoneyResponse[] shown = new MoneyResponse[AMOUNTS.length];
			for (int n = 0; n < AMOUNTS.length; n++) {
				Money amount = Money.of(rs.getBigDecimal(AMOUNTS[n]), money.defaultCurrency());
				sums[n] = sums[n].plus(amount);
				shown[n] = MoneyResponse.from(amount);
			}
			DayStatus status = rs.getObject("closing_id") != null ? rs.getBoolean("mismatch") ? DayStatus.MISMATCH : DayStatus.CLOSED
					: rs.getBoolean("to_close") ? DayStatus.OPEN : DayStatus.NO_CASH;
			return row(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("state"), status, shown);
		}, args.toArray());
		return new Days(day, today, branches,
				row(null, null, null, null, java.util.Arrays.stream(sums).map(MoneyResponse::from).toArray(MoneyResponse[]::new)));
	}

	private static Day row(UUID id, String branch, String state, DayStatus status, MoneyResponse[] a) {
		return new Day(id, branch, state, a[0], a[1], a[2], a[3], status, a[4], a[5], a[6]);
	}

}
