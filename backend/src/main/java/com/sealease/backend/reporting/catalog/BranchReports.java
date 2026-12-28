package com.sealease.backend.reporting.catalog;

import com.sealease.backend.branchcash.BranchCash;
import com.sealease.backend.investment.entity.HoldingStatus;
import com.sealease.backend.payment.entity.PaymentMethod;
import com.sealease.backend.payment.entity.PaymentStatus;
import com.sealease.backend.withdrawal.entity.WithdrawalPayoutMethod;
import com.sealease.backend.withdrawal.entity.WithdrawalStatus;

import java.util.Arrays;
import java.util.List;

import static com.sealease.backend.reporting.catalog.ReportCatalog.code;
import static com.sealease.backend.reporting.catalog.ReportCatalog.name;
import static com.sealease.backend.reporting.catalog.ReportCatalog.names;
import static com.sealease.backend.reporting.catalog.ReportColumn.date;
import static com.sealease.backend.reporting.catalog.ReportColumn.dateTime;
import static com.sealease.backend.reporting.catalog.ReportColumn.id;
import static com.sealease.backend.reporting.catalog.ReportColumn.money;
import static com.sealease.backend.reporting.catalog.ReportColumn.number;
import static com.sealease.backend.reporting.catalog.ReportColumn.status;
import static com.sealease.backend.reporting.catalog.ReportColumn.text;

/**
 * The reports by branch. Each names the branch of a row, so that branch employees see their own branches' rows only and
 * Head Office can choose one. Cash belongs to the branch that handled it; an investor's records to the investor's branch
 * now.
 */
final class BranchReports {

	private static final String[] CASH = { "BRANCH_CASH_VIEW" };
	private static final String[] INVESTORS = { "USER_VIEW" };
	private static final String[] INVESTMENTS = { "ORDER_VIEW", "FINANCE_VIEW" };
	private static final String[] WITHDRAWALS = { "WITHDRAWAL_VIEW" };

	private static final ReportColumn BRANCH = text("branch", "Branch", "b.name");
	private static final String AT_BRANCH = " JOIN investor_branches ib ON ib.user_id = u.id AND ib.to_at IS NULL JOIN branches b ON b.id = ib.branch_id ";

	private static final String CLOSING = """
			CASE WHEN c.id IS NULL THEN 'NOT_CLOSED' WHEN c.status = 'SUBMITTED' AND c.difference <> 0 THEN 'MISMATCH'
			ELSE 'CLOSED' END""";
	private static final String RESULT = "CASE WHEN c.difference = 0 THEN 'AGREES' WHEN c.difference < 0 THEN 'SHORT' ELSE 'OVER' END";
	private static final String DECISION = "CASE p.status WHEN 'PENDING' THEN 'AWAITING_APPROVAL' WHEN 'SUCCEEDED' THEN 'APPROVED' ELSE p.status END";

	private BranchReports() {
	}

	static List<ReportDefinitionBuilder> all() {
		return List.of(days(), book(),
				received("branch-cash-received", "Cash received, by date received",
						"Cash investors paid at a branch, and what Head Office decided about it.", null, "i.recorded_at", "Received"),
				received("branch-cash-approved", "Cash received, by date approved",
						"Cash payments Head Office has approved, on the day it did.", "p.status = 'SUCCEEDED'", "p.settled_at", "Approved"),
				paid(), toPay(), movements(), closings(), performance(), investors(), investments(), payments(), withdrawals());
	}

	private static ReportDefinitionBuilder report(String key, String title, String[] requires) {
		return new ReportDefinitionBuilder(key, ReportCategory.BRANCH, title).requires(requires).branch("b.id");
	}

	private static ReportColumn[] investor(ReportColumn... others) {
		List<ReportColumn> columns = new java.util.ArrayList<>(Arrays.asList(others));
		columns.addAll(1, List.of(BRANCH, text("investorCode", "Investor ID", code("u")).linkTo("user", "userId"),
				id("userId", "u.id"), text("investor", "Investor", name("u"))));
		return columns.toArray(ReportColumn[]::new);
	}

	private static ReportDefinitionBuilder days() {
		return report("branch-days", "Daily cash by branch", CASH)
			.describe("Each branch's cash in and out per day, its balance and whether the day is closed.")
			.from("""
					(SELECT e.branch_id, e.day, e.currency,
					        (array_agg(CASE WHEN e.cash_in THEN e.balance_after - e.amount ELSE e.balance_after + e.amount END ORDER BY e.seq))[1] AS opening,
					        coalesce(sum(e.amount) FILTER (WHERE e.kind = 'INVESTOR_IN'), 0) AS received,
					        coalesce(sum(e.amount) FILTER (WHERE e.kind = 'INVESTOR_OUT'), 0) AS paid,
					        coalesce(sum(e.amount) FILTER (WHERE e.kind = 'INVESTOR_REFUND'), 0) AS refunded,
					        coalesce(sum(e.amount) FILTER (WHERE e.cash_in AND e.kind <> 'INVESTOR_IN'), 0) AS other_in,
					        coalesce(sum(e.amount) FILTER (WHERE NOT e.cash_in AND e.kind NOT IN ('INVESTOR_OUT', 'INVESTOR_REFUND')), 0) AS other_out,
					        (array_agg(e.balance_after ORDER BY e.seq DESC))[1] AS closing
					 FROM branch_cash_entries e GROUP BY e.branch_id, e.day, e.currency) d
					JOIN branches b ON b.id = d.branch_id
					LEFT JOIN branch_day_closings c ON c.branch_id = d.branch_id AND c.day = d.day AND c.status <> 'REOPENED'""")
			.columns(date("day", "Day", "d.day"), BRANCH,
					money("opening", "Opening", "d.opening").notSummed(),
					money("received", "Received from investors", "d.received"),
					money("paid", "Paid to investors", "d.paid"),
					money("refunded", "Handed back to investors", "d.refunded"),
					money("otherIn", "Other cash in", "d.other_in"),
					money("otherOut", "Other cash out", "d.other_out"),
					money("closing", "Balance", "d.closing").notSummed(),
					status("status", "Day", CLOSING))
			.periodByDay("d.day", "Day")
			.choice("status", "Day", CLOSING, List.of("NOT_CLOSED", "MISMATCH", "CLOSED"))
			.search("b.name", "b.state")
			.currency("d.currency")
			.sort("day", true)
			.note("Days on which no cash moved are not listed.");
	}

	private static ReportDefinitionBuilder book() {
		return report("branch-cash-book", "Branch cash book", CASH)
			.describe("Every line of the branches' cash books with the balance after it.")
			.from("branch_cash_entries e JOIN branches b ON b.id = e.branch_id JOIN users s ON s.id = e.created_by")
			.columns(dateTime("at", "When", "e.created_at"), date("day", "Day", "e.day"), BRANCH,
					number("line", "Line", "e.seq").notSummed(),
					text("reference", "Reference", "e.reference"),
					status("kind", "Kind", "e.kind"),
					text("particulars", "Particulars", "e.particulars"),
					money("in", "In", "CASE WHEN e.cash_in THEN e.amount END"),
					money("out", "Out", "CASE WHEN NOT e.cash_in THEN e.amount END"),
					money("balance", "Balance", "e.balance_after").notSummed(),
					text("by", "Recorded by", name("s")))
			.periodByDay("e.day", "Day")
			.choice("kind", "Kind", "e.kind", names(BranchCash.Kind.values()))
			.search("e.reference", "e.particulars", "b.name", name("s"))
			.amount("e.amount")
			.currency("e.currency")
			.sort("at", true);
	}

	private static ReportDefinitionBuilder received(String key, String title, String description, String where, String date,
			String dateLabel) {
		return report(key, title, CASH)
			.describe(description)
			.from("""
					investor_cash i JOIN payments p ON p.id = i.payment_id JOIN branches b ON b.id = i.branch_id
					JOIN users u ON u.id = i.user_id JOIN users s ON s.id = i.recorded_by LEFT JOIN users a ON a.id = p.confirmed_by""")
			.where("i.kind = 'INVESTOR_IN'" + (where == null ? "" : " AND " + where))
			.columns(investor(dateTime("received", "Received", "i.recorded_at"),
					text("receipt", "Receipt", "i.reference"),
					money("amount", "Amount", "i.amount"),
					text("by", "Received by", name("s")),
					status("status", "Head Office", DECISION),
					dateTime("approved", "Approved", "CASE WHEN p.status = 'SUCCEEDED' THEN p.settled_at END"),
					text("approvedBy", "Approved by", "CASE WHEN p.status = 'SUCCEEDED' THEN " + name("a") + " END")))
			.period(date, dateLabel)
			.choice("status", "Head Office", DECISION, List.of("AWAITING_APPROVAL", "APPROVED", "REFUND_REQUIRED", "REFUNDED"))
			.search("i.reference", name("u"), code("u"), name("s"), "b.name", "b.state")
			.amount("i.amount")
			.currency("i.currency")
			.sort(dateLabel.toLowerCase(java.util.Locale.ROOT), true);
	}

	private static ReportDefinitionBuilder paid() {
		return report("branch-cash-paid", "Cash paid out, by date delivered", CASH)
			.describe("Cash a branch handed to investors: approved withdrawals, and payments given back.")
			.from("""
					investor_cash i LEFT JOIN withdrawals w ON w.id = i.withdrawal_id LEFT JOIN payments p ON p.id = i.payment_id
					JOIN branches b ON b.id = i.branch_id JOIN users u ON u.id = i.user_id JOIN users s ON s.id = i.recorded_by""")
			.where("i.kind <> 'INVESTOR_IN'")
			.columns(investor(dateTime("delivered", "Delivered", "i.recorded_at"),
					status("kind", "Kind", "i.kind"),
					text("receipt", "Receipt", "i.reference"),
					text("withdrawal", "Withdrawal", "w.reference"),
					money("amount", "Amount", "i.amount"),
					dateTime("approved", "Approved", "coalesce(w.second_approved_at, w.first_approved_at, p.refund_authorized_at)"),
					status("identity", "Identity seen", "i.identity_document"),
					text("by", "Paid by", name("s"))))
			.period("i.recorded_at", "Delivered")
			.choice("kind", "Kind", "i.kind", List.of("INVESTOR_OUT", "INVESTOR_REFUND"))
			.search("i.reference", "w.reference", name("u"), code("u"), name("s"), "b.name", "b.state")
			.amount("i.amount")
			.currency("i.currency")
			.sort("delivered", true);
	}

	private static ReportDefinitionBuilder toPay() {
		return report("branch-cash-to-pay", "Approved cash not delivered yet", CASH)
			.describe("Approved cash withdrawals investors have not collected, at the branch that pays them.")
			.from("withdrawals w JOIN users u ON u.id = w.user_id JOIN branches b ON b.id = coalesce(w.payout_branch_id, "
					+ "(SELECT id FROM branches WHERE head_office))")
			.where("w.payout_method = 'OFFICE_CASH' AND w.status IN ('APPROVED', 'BATCHED', 'PROCESSING')")
			.columns(investor(dateTime("approved", "Approved", "coalesce(w.second_approved_at, w.first_approved_at, w.created_at)"),
					text("reference", "Withdrawal", "w.reference"),
					money("amount", "To pay", "w.net_amount"),
					status("status", "Status", "w.status")))
			.search("w.reference", name("u"), code("u"), "b.name", "b.state")
			.amount("w.net_amount")
			.currency("w.currency")
			.sort("approved", false);
	}

	private static ReportDefinitionBuilder movements() {
		return report("branch-cash-movements", "Expenses, funding and transfers", CASH)
			.describe("Branch expenses, cash from Head Office, transfers, bank deposits and corrections, with their approval.")
			.branch("m.from_branch_id", "m.to_branch_id")
			.from("""
					cash_movements m LEFT JOIN branches fb ON fb.id = m.from_branch_id LEFT JOIN branches tb ON tb.id = m.to_branch_id
					JOIN users r ON r.id = m.requested_by LEFT JOIN users d ON d.id = m.decided_by""")
			.columns(dateTime("requested", "Requested", "m.requested_at"),
					text("reference", "Reference", "m.reference"),
					status("kind", "Kind", "m.kind"),
					text("from", "From", "fb.name"),
					text("to", "To", "tb.name"),
					status("category", "Expense for", "m.category"),
					text("reason", "Reason", "m.reason"),
					money("amount", "Amount", "m.amount"),
					status("status", "Status", "m.status"),
					text("by", "Requested by", name("r")),
					text("decidedBy", "Decided by", name("d")),
					dateTime("closed", "Finished", "m.closed_at"))
			.period("m.requested_at", "Requested")
			.choice("kind", "Kind", "m.kind", List.of("EXPENSE", "FUNDING", "TRANSFER", "BANK_DEPOSIT", "ADJUSTMENT"))
			.choice("category", "Expense for", "m.category", names(BranchCash.Category.values()))
			.choice("status", "Status", "m.status", names(BranchCash.Status.values()))
			.search("m.reference", "m.reason", "fb.name", "tb.name", name("r"))
			.amount("m.amount")
			.currency("m.currency")
			.sort("requested", true);
	}

	private static ReportDefinitionBuilder closings() {
		return report("branch-closings", "Daily closings, shortages and excess", CASH)
			.describe("Cash counted against the cash book at each closing, and how a difference was settled.")
			.from("""
					branch_day_closings c JOIN branches b ON b.id = c.branch_id JOIN users s ON s.id = c.submitted_by
					LEFT JOIN users d ON d.id = c.decided_by LEFT JOIN cash_movements m ON m.id = c.movement_id""")
			.columns(date("day", "Day", "c.day"), BRANCH,
					money("expected", "Expected", "c.expected").notSummed(),
					money("carried", "Not settled before", "c.carried").notSummed(),
					money("counted", "Counted", "c.counted").notSummed(),
					money("difference", "Difference", "c.difference"),
					status("result", "Result", RESULT),
					status("status", "Status", "c.status"),
					text("explanation", "Explanation", "c.explanation"),
					text("by", "Closed by", name("s")),
					text("decidedBy", "Decided by", name("d")),
					text("correction", "Correction", "m.reference"))
			.periodByDay("c.day", "Day")
			.choice("result", "Result", RESULT, List.of("SHORT", "OVER", "AGREES"))
			.choice("status", "Status", "c.status", names(BranchCash.ClosingStatus.values()))
			.search("b.name", "b.state", "c.explanation", name("s"))
			.currency("c.currency")
			.sort("day", true);
	}

	private static ReportDefinitionBuilder performance() {
		return report("branch-performance", "Branch performance", INVESTMENTS)
			.describe("Investors and investments of each branch: new ones in the period, and those running now.")
			.from("""
					branches b LEFT JOIN LATERAL (
					    SELECT count(DISTINCT ib.user_id) AS investors, count(DISTINCT h.user_id) FILTER (WHERE h.status = 'ACTIVE') AS invested,
					           count(DISTINCT ib.user_id) FILTER (WHERE u.created_at >= :periodFrom AND u.created_at < :periodTo) AS joined,
					           count(h.id) FILTER (WHERE h.confirmed_at >= :periodFrom AND h.confirmed_at < :periodTo) AS investments,
					           coalesce(sum(h.amount) FILTER (WHERE h.confirmed_at >= :periodFrom AND h.confirmed_at < :periodTo), 0) AS capital,
					           coalesce(sum(h.amount) FILTER (WHERE h.status = 'ACTIVE'), 0) AS running
					    FROM investor_branches ib JOIN users u ON u.id = ib.user_id LEFT JOIN holdings h ON h.user_id = ib.user_id
					    WHERE ib.branch_id = b.id AND ib.to_at IS NULL) x ON TRUE""")
			.columns(BRANCH, text("state", "State", "b.state"),
					number("investors", "Investors now", "x.investors").summed(),
					number("invested", "With an investment now", "x.invested").summed(),
					number("joined", "New investors", "x.joined").summed(),
					number("investments", "New investments", "x.investments").summed(),
					money("capital", "Newly invested", "x.capital"),
					money("running", "Invested now", "x.running"))
			.search("b.name", "b.state")
			.sort("running", true)
			.note("An investor counts for the branch they belong to now, with everything they ever invested.");
	}

	private static ReportDefinitionBuilder investors() {
		return report("branch-investors", "Investors by branch", INVESTORS)
			.describe("The investors of each branch with what they have invested and earned.")
			.from("users u" + AT_BRANCH + """
					 LEFT JOIN LATERAL (
					    SELECT coalesce(sum(h.amount) FILTER (WHERE h.status = 'ACTIVE'), 0) AS running,
					           coalesce(sum(ra.credited_rent), 0) AS earned, min(h.lease_ends_on) FILTER (WHERE h.status = 'ACTIVE') AS ends
					    FROM holdings h LEFT JOIN rent_accruals ra ON ra.holding_id = h.id WHERE h.user_id = u.id) x ON TRUE""")
			.columns(investor(dateTime("since", "At the branch since", "ib.from_at"),
					status("status", "Account", "u.status"),
					money("running", "Invested now", "x.running"),
					money("earned", "Returns credited", "x.earned"),
					date("ends", "Next maturity", "x.ends")))
			.period("ib.from_at", "At the branch since")
			.search(name("u"), code("u"), "b.name", "b.state")
			.sort("since", true);
	}

	private static ReportDefinitionBuilder investments() {
		return report("branch-investments", "Investments by branch", INVESTMENTS)
			.describe("Each investment of a branch's investors, with its maturity.")
			.from("holdings h JOIN users u ON u.id = h.user_id" + AT_BRANCH + """
					 JOIN investment_products p ON p.id = h.product_id JOIN orders o ON o.id = h.order_id
					LEFT JOIN rent_accruals ra ON ra.holding_id = h.id""")
			.columns(investor(dateTime("confirmed", "Invested", "h.confirmed_at"),
					text("order", "Order", "o.order_number").linkTo("order", "orderId"),
					id("orderId", "o.id"),
					text("plan", "Plan", "p.code"),
					money("amount", "Amount", "h.amount"),
					money("earned", "Returns credited", "coalesce(ra.credited_rent, 0)"),
					date("maturity", "Maturity", "h.lease_ends_on"),
					status("status", "Status", "h.status")))
			.period("h.confirmed_at", "Invested")
			.choice("status", "Status", "h.status", names(HoldingStatus.values()))
			.search("o.order_number", "p.code", name("u"), code("u"), "b.name", "b.state")
			.amount("h.amount")
			.currency("h.currency")
			.sort("confirmed", true);
	}

	private static ReportDefinitionBuilder payments() {
		return report("branch-payments", "Investor payments by branch", INVESTMENTS)
			.describe("What a branch's investors paid, by bank or in cash, and its status.")
			.from("payments p JOIN orders o ON o.id = p.order_id JOIN users u ON u.id = p.user_id" + AT_BRANCH)
			.columns(investor(dateTime("created", "Started", "p.created_at"),
					text("order", "Order", "o.order_number").linkTo("order", "orderId"),
					id("orderId", "o.id"),
					status("method", "Method", "p.method"),
					money("amount", "Amount", "p.amount"),
					status("status", "Status", "p.status"),
					dateTime("settled", "Confirmed", "p.settled_at")))
			.period("p.created_at", "Started")
			.choice("status", "Status", "p.status", names(PaymentStatus.values()))
			.choice("method", "Method", "p.method", names(PaymentMethod.values()))
			.search("o.order_number", name("u"), code("u"), "b.name", "b.state")
			.amount("p.amount")
			.currency("p.currency")
			.sort("created", true);
	}

	private static ReportDefinitionBuilder withdrawals() {
		return report("branch-withdrawals", "Investor withdrawals by branch", WITHDRAWALS)
			.describe("What a branch's investors withdrew, by bank or in cash, and its status.")
			.from("withdrawals w JOIN users u ON u.id = w.user_id" + AT_BRANCH)
			.columns(investor(dateTime("requested", "Requested", "w.created_at"),
					text("reference", "Withdrawal", "w.reference"),
					status("method", "Method", "w.payout_method"),
					money("amount", "Amount", "w.amount"),
					money("net", "Paid to the investor", "w.net_amount"),
					status("status", "Status", "w.status"),
					dateTime("paid", "Paid", "CASE WHEN w.status = 'PAID' THEN w.closed_at END")))
			.period("w.created_at", "Requested")
			.choice("status", "Status", "w.status", names(WithdrawalStatus.values()))
			.choice("method", "Method", "w.payout_method", names(WithdrawalPayoutMethod.values()))
			.search("w.reference", name("u"), code("u"), "b.name", "b.state")
			.amount("w.amount")
			.currency("w.currency")
			.sort("requested", true);
	}

}
