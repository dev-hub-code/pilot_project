package com.sealease.backend.dashboard;

import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.branch.service.InvestorCashBranches;
import com.sealease.backend.branchcash.BranchDayService;
import com.sealease.backend.branchcash.CashBook;
import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.money.MoneyProperties;
import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.common.time.DisplayTimeZone;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.security.AuthenticatedUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The admin home page: each section appears only for those allowed to see the data behind it. */
@RestController
public class DashboardController {

	/** A count, or an amount of money when {@code amount} is given. */
	public record Metric(String label, long value, String href, MoneyResponse amount) {
	}

	public record Section(String key, String title, List<Metric> metrics) {
	}

	/**
	 * Work waiting that the viewer may do themselves.
	 *
	 * @param count  waiting for anyone, or held by the viewer
	 * @param mine   of those, how many the viewer holds
	 * @param urgent something went wrong and money is stuck until it is resolved
	 */
	public record Task(String key, String label, long count, long mine, boolean urgent, String href) {
	}

	/** As TicketStatus.isActive: waiting for, or being worked on by, staff. */
	private static final String ACTIVE_TICKETS =
			"status IN ('NEW', 'OPEN', 'IN_PROGRESS', 'WAITING_ON_INTERNAL', 'ESCALATED', 'REOPENED')";

	/** Whoever approved a withdrawal does not pay it. */
	private static final String NOT_APPROVED_BY =
			"first_approved_by IS DISTINCT FROM ? AND second_approved_by IS DISTINCT FROM ?";

	private static final String INVESTORS = """
			SELECT DISTINCT ur.user_id FROM user_roles ur
			         JOIN role_permissions rp ON rp.role_id = ur.role_id
			         JOIN permissions p ON p.id = rp.permission_id
			WHERE p.code = 'INVESTOR_PORTAL'""";

	private final BranchDayService branchDays;
	private final MoneyProperties money;
	private final BranchAccess access;
	private final JdbcTemplate jdbc;
	private final DisplayTimeZone display;
	private final Clock clock;

	public DashboardController(JdbcTemplate jdbc, BranchAccess access, DisplayTimeZone display, Clock clock,
			BranchDayService branchDays, MoneyProperties money) {
		this.branchDays = branchDays;
		this.money = money;
		this.display = display;
		this.clock = clock;
		this.access = access;
		this.jdbc = jdbc;
	}

	@GetMapping("/api/v1/admin/dashboard")
	@PreAuthorize("isAuthenticated()")
	public List<Section> dashboard(AuthenticatedUser viewer) {
		Set<String> held = viewer.permissions();
		if (held.contains(PermissionCode.INVESTOR_PORTAL.name())) {
			return List.of();
		}
		UUID me = viewer.userId();
		Set<UUID> limit = access.limitOf(viewer);
		Object[] at = limit == null ? new Object[0] : new Object[] { limit.toArray(UUID[]::new) };
		String investorAt = limit == null ? "" : " AND user_id IN (SELECT user_id FROM investor_branches"
				+ " WHERE to_at IS NULL AND branch_id = ANY (?))";
		String staffAt = limit == null ? "" : " AND user_id IN (SELECT user_id FROM staff_branches WHERE branch_id = ANY (?))";
		String leadAt = limit == null ? "" : " AND branch_id = ANY (?)";
		List<Section> sections = new ArrayList<>();
		add(sections, "today", "Today", today(viewer));
		add(sections, "platform", "Platform", java.util.Arrays.asList(
				when(held, PermissionCode.STAFF_ACCOUNT_VIEW, "Employees", "SELECT count(DISTINCT user_id) FROM user_roles WHERE user_id NOT IN (" + INVESTORS + ")" + staffAt, "/platform/staff", at),
				when(held, PermissionCode.DEPARTMENT_MANAGE, "Active departments", "SELECT count(*) FROM departments WHERE active", "/platform/departments"),
				when(held, PermissionCode.ROLE_VIEW, "Roles", "SELECT count(*) FROM roles", "/platform/roles"),
				when(held, PermissionCode.BRANCH_MANAGE, "Active branches", "SELECT count(*) FROM branches WHERE active", "/platform/branches"),
				when(held, PermissionCode.APPROVAL_VIEW, "Approvals waiting", "SELECT count(*) FROM approval_requests WHERE status = 'PENDING'", "/platform/approvals")));
		add(sections, "investors", "Investor relations", java.util.Arrays.asList(
				when(held, PermissionCode.USER_VIEW, "Investors", "SELECT count(*) FROM (" + INVESTORS + ") i WHERE TRUE" + investorAt, "/platform/users", at),
				when(held, PermissionCode.USER_VIEW, "New in 7 days", "SELECT count(*) FROM (" + INVESTORS + ") i WHERE user_id IN (SELECT id FROM users WHERE created_at > now() - interval '7 days')" + investorAt, "/platform/users", at),
				when(held, PermissionCode.ORDER_VIEW, "With an investment now", "SELECT count(DISTINCT user_id) FROM holdings WHERE status = 'ACTIVE'" + investorAt, "/platform/orders", at),
				held.contains(PermissionCode.ORDER_VIEW.name()) ? sum("Invested now", "/platform/orders", "SELECT coalesce(sum(amount), 0) FROM holdings WHERE status = 'ACTIVE'" + investorAt, at) : null,
				when(held, PermissionCode.INVESTOR_CARE, "Leases ending in 90 days", "SELECT count(*) FROM holdings WHERE status = 'ACTIVE' AND lease_ends_on <= current_date + 90" + investorAt, "/platform/maturities", at)));
		add(sections, "investments", "Investment operations", java.util.Arrays.asList(
				when(held, PermissionCode.INVESTMENT_VIEW, "Open plans", "SELECT count(*) FROM investment_products WHERE status = 'OPEN'", "/platform/products"),
				when(held, PermissionCode.ORDER_VIEW, "Orders awaiting payment", "SELECT count(*) FROM orders WHERE status = 'PENDING_PAYMENT'" + investorAt, "/platform/orders", at),
				when(held, PermissionCode.ORDER_VIEW, "Confirmed orders", "SELECT count(*) FROM orders WHERE status = 'CONFIRMED'" + investorAt, "/platform/orders", at)));
		add(sections, "finance", "Finance", java.util.Arrays.asList(
				when(held, PermissionCode.FINANCE_VIEW, "Pending payments", "SELECT count(*) FROM payments WHERE status = 'PENDING'", "/platform/payments"),
				when(held, PermissionCode.FINANCE_VIEW, "Confirmed payments", "SELECT count(*) FROM payments WHERE status = 'SUCCEEDED'", "/platform/payments"),
				when(held, PermissionCode.WITHDRAWAL_VIEW, "Withdrawals to decide", "SELECT count(*) FROM withdrawals WHERE status IN ('SUBMITTED', 'UNDER_REVIEW', 'ON_HOLD', 'PENDING_APPROVAL')" + investorAt, "/platform/withdrawals", at)));
		add(sections, "compliance", "Compliance", java.util.Arrays.asList(
				when(held, PermissionCode.KYC_REVIEW, "Pending KYC", "SELECT count(*) FROM kyc_submissions WHERE status = 'PENDING'", "/platform/verification"),
				when(held, PermissionCode.KYC_REVIEW, "Rejected KYC", "SELECT count(*) FROM kyc_submissions WHERE status = 'REJECTED'", "/platform/verification"),
				when(held, PermissionCode.BANK_ACCOUNT_VERIFY, "Pending bank verification", "SELECT count(*) FROM bank_accounts WHERE status = 'PENDING_VERIFICATION'", "/platform/verification")));
		add(sections, "support", "Customer support", java.util.Arrays.asList(
				when(held, PermissionCode.SUPPORT_TICKET_VIEW, "Open tickets", "SELECT count(*) FROM support_tickets WHERE " + ACTIVE_TICKETS, "/platform/support"),
				when(held, PermissionCode.SUPPORT_TICKET_VIEW, "Unassigned", "SELECT count(*) FROM support_tickets WHERE " + ACTIVE_TICKETS + " AND assignee_id IS NULL", "/platform/support"),
				held.contains(PermissionCode.SUPPORT_TICKET_VIEW.name()) ? metric("Assigned to me", "/platform/support",
						"SELECT count(*) FROM support_tickets WHERE " + ACTIVE_TICKETS + " AND assignee_id = ?", me) : null));
		add(sections, "sales", "Sales", java.util.Arrays.asList(
				when(held, PermissionCode.LEAD_VIEW, "New leads in 7 days", "SELECT count(*) FROM leads WHERE created_at > now() - interval '7 days'" + leadAt, "/platform/leads", at),
				when(held, PermissionCode.LEAD_VIEW, "Won leads", "SELECT count(*) FROM leads WHERE stage = 'WON'" + leadAt, "/platform/leads", at),
				held.contains(PermissionCode.LEAD_VIEW.name()) ? metric("Assigned to me", "/platform/leads",
						"SELECT count(*) FROM leads WHERE owner_id = ?", me) : null));
		add(sections, "partners", "Partner operations", java.util.Arrays.asList(
				when(held, PermissionCode.FINANCE_VIEW, "Referrals", "SELECT count(*) FROM referrals", "/platform/referrals"),
				when(held, PermissionCode.FINANCE_VIEW, "Commissions paid", "SELECT count(*) FROM referral_earnings", "/platform/referrals")));
		return sections;
	}

	/** Today's money: the bank's for who handles it, the cash of the branches the viewer sees. */
	private List<Metric> today(AuthenticatedUser viewer) {
		LocalDate today = LocalDate.now(clock.withZone(display.zone()));
		java.sql.Timestamp since = java.sql.Timestamp.from(today.atStartOfDay(display.zone()).toInstant());
		boolean finance = may(viewer, PermissionCode.FINANCE_VIEW);
		List<Metric> metrics = new ArrayList<>();
		if (finance || may(viewer, PermissionCode.PAYMENT_CONFIRM)) {
			metrics.add(sum("Confirmed by bank", "/platform/payments",
					"SELECT coalesce(sum(amount), 0) FROM payments WHERE status = 'SUCCEEDED' AND method <> 'OFFICE_CASH' AND settled_at >= ?", since));
			metrics.add(sum("Confirmed in cash", "/platform/payments",
					"SELECT coalesce(sum(amount), 0) FROM payments WHERE status = 'SUCCEEDED' AND method = 'OFFICE_CASH' AND settled_at >= ?", since));
		}
		if (finance || may(viewer, PermissionCode.WITHDRAWAL_PROCESS)) {
			metrics.add(sum("Paid out by bank", "/platform/withdrawals",
					"SELECT coalesce(sum(net_amount), 0) FROM withdrawals WHERE status = 'PAID' AND payout_method = 'BANK_TRANSFER' AND closed_at >= ?", since));
		}
		if (may(viewer, PermissionCode.BRANCH_CASH_VIEW)) {
			String page = "/platform/branch-cash/days";
			BranchDayService.Days days = branchDays.days(viewer, today);
			BranchDayService.Day total = days.total();
			metrics.add(amount("Cash received from investors", page, total.received()));
			metrics.add(amount("Cash paid to investors", page, total.paid()));
			metrics.add(amount("Branch expenses", page, total.expenses()));
			metrics.add(amount("Cash held now", "/platform/branch-cash", total.balance()));
			metrics.add(amount("Cash waiting for Head Office", page, total.toApprove()));
			metrics.add(amount("Approved cash to hand over", page, total.toDeliver()));
			metrics.add(new Metric("Days still open", days.branches().stream().filter(d -> d.status() == BranchDayService.DayStatus.OPEN).count(),
					"/platform/branch-cash/closings", null));
			metrics.add(amount("Differences not settled", "/platform/branch-cash/closings", total.unsettled()));
		}
		return metrics;
	}

	/**
	 * What needs the viewer's attention: per kind of work, the items they are allowed to act on now. Items a colleague
	 * holds, the viewer's own money, and requests waiting on the investor are left out; so are kinds with nothing waiting.
	 */
	@GetMapping("/api/v1/admin/dashboard/tasks")
	@PreAuthorize("isAuthenticated()")
	public List<Task> tasks(AuthenticatedUser viewer) {
		if (viewer.hasPermission(PermissionCode.INVESTOR_PORTAL.name())) {
			return List.of();
		}
		UUID me = viewer.userId();
		List<Task> tasks = new ArrayList<>();
		if (may(viewer, PermissionCode.WITHDRAWAL_PROCESS)) {
			tasks.add(task("failed-payouts", "Failed payouts to resolve", true, "/platform/withdrawals?status=FAILED", null, me,
					"withdrawals WHERE status = 'FAILED' AND user_id <> ?", me));
		}
		if (may(viewer, PermissionCode.PAYMENT_CONFIRM)) {
			tasks.add(task("bank-payments", "Bank payments to verify", false, "/platform/payments?view=bank", "task_assignee_id", me,
					"payments WHERE status = 'PENDING' AND method = 'BANK_TRANSFER' AND deposit_submitted_at IS NOT NULL AND user_id <> ?", me));
			tasks.add(task("cash-payments", "Cash payments to confirm", false, "/platform/payments?view=office", "task_assignee_id", me,
					"payments WHERE status = 'PENDING' AND method = 'OFFICE_CASH' AND receipt_submitted_at IS NOT NULL "
							+ "AND user_id <> ? AND cash_received_by IS DISTINCT FROM ?", me, me));
		}
		boolean reviews = may(viewer, PermissionCode.WITHDRAWAL_REVIEW);
		boolean approves = may(viewer, PermissionCode.WITHDRAWAL_APPROVE);
		if (reviews) {
			tasks.add(task("withdrawals-review", "Withdrawals to review", false, "/platform/withdrawals?stage=new", "review_assignee_id", me,
					"withdrawals WHERE status IN ('SUBMITTED', 'UNDER_REVIEW') AND user_id <> ?", me));
		}
		if (approves) {
			tasks.add(task("withdrawals-approve", "Withdrawals to approve", false, "/platform/withdrawals?status=PENDING_APPROVAL", null, me,
					"withdrawals WHERE status = 'PENDING_APPROVAL' AND origin <> 'SCHEDULED' AND user_id <> ? AND reviewed_by IS DISTINCT FROM ?"
							+ " AND first_approved_by IS DISTINCT FROM ?", me, me, me));
			tasks.add(task("payout-runs-approve", "Payout runs to approve", false, "/platform/withdrawals/runs", null, me,
					"withdrawal_runs WHERE status = 'PENDING_APPROVAL' AND triggered_by <> ?", me));
		}
		if (reviews || approves) {
			// Held during review: the reviewers' to resume; held after it: the approvers'.
			String theirs = reviews && approves ? "" : " AND (reviewed_by IS NULL AND first_approved_by IS NULL) = " + reviews;
			tasks.add(task("withdrawals-hold", "Withdrawals on hold", false, "/platform/withdrawals?status=ON_HOLD", null, me,
					"withdrawals WHERE status = 'ON_HOLD' AND NOT info_requested AND user_id <> ?" + theirs, me));
		}
		if (may(viewer, PermissionCode.WITHDRAWAL_PROCESS)) {
			tasks.add(task("withdrawals-pay", "Withdrawals ready to pay", false, "/platform/withdrawals?stage=ready", null, me,
					"withdrawals WHERE status = 'APPROVED' AND origin = 'REQUESTED' AND user_id <> ? AND " + NOT_APPROVED_BY, me, me, me));
		}
		if (may(viewer, PermissionCode.WITHDRAWAL_PROCESS) || may(viewer, PermissionCode.FINANCE_TASK_PROCESS)) {
			tasks.add(task("payouts-record", "Payouts to make and record", false, "/platform/withdrawals?stage=processing", "task_assignee_id", me,
					"withdrawals WHERE status IN ('BATCHED', 'PROCESSING') AND user_id <> ? AND " + NOT_APPROVED_BY, me, me, me));
		}
		branchCashTasks(viewer, me, tasks);
		if (may(viewer, PermissionCode.KYC_REVIEW)) {
			tasks.add(task("kyc", "Identity checks to review", false, "/platform/verification", "assigned_to", me,
					"kyc_submissions WHERE status = 'PENDING'"));
		}
		if (may(viewer, PermissionCode.BANK_ACCOUNT_VERIFY)) {
			tasks.add(task("bank-accounts", "Bank accounts to verify", false, "/platform/verification", "assigned_to", me,
					"bank_accounts WHERE status = 'PENDING_VERIFICATION' AND removed_at IS NULL"));
		}
		if (may(viewer, PermissionCode.APPROVAL_DECIDE)) {
			tasks.add(task("approvals", "Approvals to decide", false, "/platform/approvals", null, me,
					"approval_requests WHERE status = 'PENDING' AND created_by <> ?", me));
		}
		if (may(viewer, PermissionCode.SUPPORT_TICKET_MANAGE) || may(viewer, PermissionCode.FINANCE_TICKET_HANDLE)) {
			tasks.add(task("tickets", "Support tickets to answer", false, "/platform/support", "assignee_id", me,
					"support_tickets WHERE " + ACTIVE_TICKETS
							+ (may(viewer, PermissionCode.SUPPORT_TICKET_MANAGE) ? "" : " AND team = 'FINANCE'")));
		}
		if (may(viewer, PermissionCode.INVESTOR_CARE)) {
			Set<UUID> limit = access.limitOf(viewer);
			List<Object> args = new ArrayList<>(List.of(LocalDate.now(clock.withZone(display.zone()))));
			if (limit != null) {
				args.add(limit.toArray(UUID[]::new));
			}
			tasks.add(task("follow-ups", "Your follow-ups due", false, "/platform/follow-ups?mine=true", "created_by", me,
					"investor_follow_ups WHERE done_at IS NULL AND due_on <= ?" + (limit == null ? ""
							: " AND user_id IN (SELECT user_id FROM investor_branches WHERE to_at IS NULL AND branch_id = ANY (?))"),
					args.toArray()));
		}
		return tasks.stream().filter(t -> t.count() > 0).toList();
	}

	/** As BranchCashService.allowed: what waits for this viewer, never both halves of the same movement. */
	private void branchCashTasks(AuthenticatedUser viewer, UUID me, List<Task> tasks) {
		boolean handles = may(viewer, PermissionCode.BRANCH_CASH_MANAGE);
		boolean approves = may(viewer, PermissionCode.BRANCH_CASH_APPROVE);
		boolean confirms = may(viewer, PermissionCode.BRANCH_DEPOSIT_CONFIRM);
		boolean serves = may(viewer, PermissionCode.BRANCH_CASH_DESK);
		boolean reviews = may(viewer, PermissionCode.BRANCH_DAY_REVIEW);
		boolean closes = may(viewer, PermissionCode.BRANCH_DAY_CLOSE);
		if (!handles && !approves && !confirms && !serves && !reviews && !closes) {
			return;
		}
		String page = "/platform/branch-cash/movements";
		if (approves) {
			tasks.add(task("branch-cash-mismatch", "Branch cash differences to settle", true, page, null, me,
					"cash_movements WHERE status = 'MISMATCH' AND sent_by <> ? AND counted_by <> ?", me, me));
			tasks.add(task("branch-cash-approve", "Branch cash requests to approve", false, page, null, me,
					"cash_movements WHERE status = 'REQUESTED' AND requested_by <> ?", me));
		}
		String closings = "/platform/branch-cash/closings";
		if (approves) {
			tasks.add(task("branch-day-difference", "Daily closings with a difference", true, closings, null, me,
					"branch_day_closings WHERE status = 'SUBMITTED' AND difference <> 0 AND submitted_by <> ?", me));
		}
		if (reviews || approves) {
			tasks.add(task("branch-day-review", "Daily closings to accept", false, closings, null, me,
					"branch_day_closings WHERE status = 'SUBMITTED' AND difference = 0 AND submitted_by <> ?", me));
		}
		LocalDate today = LocalDate.now(clock.withZone(display.zone()));
		if (reviews) {
			// Their own office's day is a task of who keeps its cash.
			tasks.add(task("branch-days-late", "Branches with an earlier day not closed", true, "/platform/branch-cash", null, me,
					"branches b WHERE NOT b.head_office AND " + CashBook.OVERDUE, today));
		}
		if (confirms) {
			tasks.add(task("branch-cash-deposits", "Branch bank deposits to confirm", false, page, null, me,
					"cash_movements WHERE status = 'IN_TRANSIT' AND kind = 'BANK_DEPOSIT' AND sent_by <> ?", me));
		}
		Set<UUID> limit = access.limitOf(viewer);
		UUID[] own = limit == null
				? jdbc.queryForList("SELECT id FROM branches WHERE head_office", UUID.class).toArray(UUID[]::new)
				: limit.toArray(UUID[]::new);
		if (approves || handles) {
			String over = "branches b WHERE b.cash_limit < (SELECT balance_after FROM branch_cash_entries e WHERE e.branch_id = b.id ORDER BY seq DESC LIMIT 1)";
			tasks.add(approves ? task("branch-over-limit", "Branches over their cash limit", true, "/platform/branch-cash", null, me, over)
					: task("branch-over-limit", "Branches over their cash limit", true, "/platform/branch-cash", null, me,
							over + " AND b.id = ANY (?)", (Object) own));
		}
		if (approves) {
			tasks.add(task("branch-cash-stranded", "Branches with cash waiting that they no longer handle", true, "/platform/branch-cash",
					null, me, "branches b WHERE " + InvestorCashBranches.STRANDED + " > 0"));
		}
		if (serves) {
			String desk = "/platform/branch-cash/desk";
			tasks.add(task("cash-desk-pay", "Approved cash to pay investors", false, desk, null, me, """
					withdrawals w JOIN branches b ON b.id = w.payout_branch_id AND b.active AND b.cash_payouts
					WHERE b.id = ANY (?)
					  AND (w.status = 'PROCESSING' OR (w.status = 'APPROVED' AND w.origin = 'REQUESTED'))""", (Object) own));
			tasks.add(task("cash-desk-refund", "Cash to hand back to investors", false, desk, null, me,
					"payments WHERE status = 'REFUND_REQUIRED' AND refund_authorized_by <> ? AND cash_branch_id = ANY (?)", me, own));
		}
		if (closes) {
			tasks.add(task("branch-day-overdue", "Branches with a day to close", true, closings, null, me,
					"branches b WHERE b.id = ANY (?) AND " + CashBook.OVERDUE, own, today));
		}
		if (handles) {
			tasks.add(task("branch-cash-send", "Approved cash to send or pay", false, page, null, me,
					"cash_movements WHERE status = 'APPROVED' AND decided_by <> ? AND (from_branch_id = ANY (?)"
							+ (limit == null ? " OR kind = 'FUNDING')" : ")"), me, own));
			tasks.add(task("branch-cash-count", "Cash to count on arrival", false, page, null, me,
					"cash_movements WHERE status = 'IN_TRANSIT' AND sent_by <> ? AND to_branch_id = ANY (?)", me, own));
		}
	}

	private static boolean may(AuthenticatedUser viewer, PermissionCode permission) {
		return viewer.hasPermission(permission.name());
	}

	/** @param holder the column naming who works on an item; null when nobody takes them */
	private Task task(String key, String label, boolean urgent, String href, String holder, UUID me, String from,
			Object... args) {
		String sql = holder == null ? "SELECT count(*), 0 FROM " + from
				: "SELECT count(*), count(" + holder + ") FROM " + from + " AND (" + holder + " IS NULL OR " + holder + " = ?)";
		List<Object> all = new ArrayList<>(List.of(args));
		if (holder != null) {
			all.add(me);
		}
		return jdbc.queryForObject(sql, (rs, i) -> new Task(key, label, rs.getLong(1), rs.getLong(2), urgent, href),
				all.toArray());
	}

	private Metric when(Set<String> held, PermissionCode needed, String label, String sql, String href, Object... args) {
		return held.contains(needed.name()) ? metric(label, href, sql, args) : null;
	}

	private Metric metric(String label, String href, String sql, Object... args) {
		Long value = jdbc.queryForObject(sql, Long.class, args);
		return new Metric(label, value == null ? 0 : value, href, null);
	}

	private Metric sum(String label, String href, String sql, Object... args) {
		return amount(label, href, MoneyResponse.from(Money.of(jdbc.queryForObject(sql, java.math.BigDecimal.class, args),
				money.defaultCurrency())));
	}

	private static Metric amount(String label, String href, MoneyResponse amount) {
		return new Metric(label, 0, href, amount);
	}

	private static void add(List<Section> sections, String key, String title, List<Metric> metrics) {
		List<Metric> shown = metrics.stream().filter(java.util.Objects::nonNull).toList();
		if (!shown.isEmpty()) {
			sections.add(new Section(key, title, shown));
		}
	}

}
