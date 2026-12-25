package com.sealease.backend.branch.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Whether an investor's own branch takes and pays their cash itself. Head Office switches this on per branch. */
@Component
public class InvestorCashBranches {

	/** The branch as an investor needs to find it; not {@code open} while it does not do this, and the address says so. */
	public record CashBranch(UUID id, String name, String address, boolean open) {
	}

	/** Of a branch b: cash orders it is to take, and approved payouts it is to hand over. */
	private static final String TO_TAKE = """
			(SELECT count(*) FROM payments p JOIN orders o ON o.id = p.order_id AND o.status = 'PENDING_PAYMENT' AND o.expires_at > now()
			 WHERE p.collect_branch_id = b.id AND p.status = 'PENDING' AND p.receipt_number IS NULL)""";
	private static final String TO_PAY = """
			(SELECT count(*) FROM withdrawals w WHERE w.payout_branch_id = b.id
			 AND (w.status = 'PROCESSING' OR (w.status = 'APPROVED' AND w.origin = 'REQUESTED')))""";

	/** Of a branch b: whether it has a cash order to take, or a cash withdrawal not finished, whatever its status. */
	public static final String TO_MOVE = "(" + TO_TAKE + """
			 > 0 OR EXISTS (SELECT 1 FROM withdrawals w WHERE w.payout_branch_id = b.id
			                AND w.status NOT IN ('PAID', 'RETURNED', 'REJECTED', 'CANCELLED')))""";

	/** Of a branch b: whether cash it took is not decided on yet, or is still to be handed back. */
	public static final String UNDECIDED = """
			EXISTS (SELECT 1 FROM payments p WHERE p.cash_branch_id = b.id AND p.status IN ('PENDING', 'REFUND_REQUIRED'))""";

	/** Of a branch b: what waits there though the branch no longer does it, until Head Office moves it. */
	public static final String STRANDED = "(CASE WHEN b.active AND b.cash_collections THEN 0 ELSE " + TO_TAKE
			+ " END + CASE WHEN b.active AND b.cash_payouts THEN 0 ELSE " + TO_PAY + " END)";

	private final JdbcTemplate jdbc;

	public InvestorCashBranches(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * The investor's branch, if it takes cash; empty when the office's own procedure applies. Only for a new payment:
	 * from then on the payment has its own branch.
	 */
	@Transactional(readOnly = true)
	public Optional<CashBranch> collecting(UUID investorId) {
		return branch("cash_collections", investorId);
	}

	/** As {@link #collecting}, for a new cash withdrawal. */
	@Transactional(readOnly = true)
	public Optional<CashBranch> paying(UUID investorId) {
		return branch("cash_payouts", investorId);
	}

	/** Where the investor collects cash: where their latest open cash withdrawal is paid, else where a new one would be. */
	@Transactional(readOnly = true)
	public Optional<CashBranch> collectionPoint(UUID investorId) {
		List<Optional<UUID>> open = jdbc.query("""
				SELECT payout_branch_id FROM withdrawals WHERE user_id = ? AND payout_method = 'OFFICE_CASH'
				AND status NOT IN ('PAID', 'RETURNED', 'REJECTED', 'CANCELLED') ORDER BY created_at DESC LIMIT 1""",
				(rs, i) -> Optional.ofNullable(rs.getObject(1, UUID.class)), investorId);
		return open.isEmpty() ? paying(investorId) : open.getFirst().map(id -> byId(id, "cash_payouts"));
	}

	/** Where a payment's cash is brought, given its branch. */
	@Transactional(readOnly = true)
	public CashBranch taking(UUID branchId) {
		return byId(branchId, "cash_collections");
	}

	/** Where a cash withdrawal is collected, given its branch. */
	@Transactional(readOnly = true)
	public CashBranch handingOver(UUID branchId) {
		return byId(branchId, "cash_payouts");
	}

	/** While the branch does not do this, its address would send the investor there for nothing. */
	private CashBranch byId(UUID branchId, String enabled) {
		return jdbc.queryForObject("SELECT id, name, address, active AND " + enabled + " AS open FROM branches WHERE id = ?",
				(rs, i) -> new CashBranch(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("open")
						? rs.getString("address") : "This branch does not handle cash at the moment. Please contact us before you visit.",
						rs.getBoolean("open")), branchId);
	}

	@Transactional(readOnly = true)
	public String name(UUID branchId) {
		return jdbc.queryForObject("SELECT name FROM branches WHERE id = ?", String.class, branchId);
	}

	private Optional<CashBranch> branch(String enabled, UUID investorId) {
		return jdbc.query("SELECT b.id, b.name, b.address FROM investor_branches ib JOIN branches b ON b.id = ib.branch_id "
				+ "WHERE ib.user_id = ? AND ib.to_at IS NULL AND b.active AND b." + enabled, (rs, i) -> new CashBranch(
						rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("address"), true), investorId)
			.stream().findFirst();
	}

}
