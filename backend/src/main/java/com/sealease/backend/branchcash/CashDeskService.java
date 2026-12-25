package com.sealease.backend.branchcash;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.branchcash.BranchCash.DeskItem;
import com.sealease.backend.branchcash.BranchCash.DeskRecord;
import com.sealease.backend.branchcash.BranchCash.HandOverRequest;
import com.sealease.backend.branchcash.BranchCash.Identity;
import com.sealease.backend.branchcash.BranchCash.Kind;
import com.sealease.backend.branchcash.BranchCash.MoveRequest;
import com.sealease.backend.branchcash.BranchCash.TakeCashRequest;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.money.MoneyProperties;
import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.common.time.DisplayTimeZone;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.payment.service.PaymentService;
import com.sealease.backend.reporting.engine.ReportDocument;
import com.sealease.backend.reporting.engine.ReportDocument.Row;
import com.sealease.backend.reporting.engine.ReportRenderer;
import com.sealease.backend.security.AuthenticatedUser;
import com.sealease.backend.user.entity.UserCodes;
import com.sealease.backend.withdrawal.service.PayoutBatchService;
import com.sealease.backend.withdrawal.service.WithdrawalPaymentService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Investors' cash at a branch. Each cash payment and withdrawal has the branch that handles it, set when it was made and
 * changed only by Head Office ({@link #move}), wherever the investor belongs since. The branch takes the cash of a pending
 * cash payment, which Head Office then confirms or refuses; pays withdrawals Head Office approved; and hands back cash Head
 * Office allowed to be refunded. The payment and the withdrawal keep their own rules and statuses; this adds the branch's
 * side: whose cash it is, the book, the limits and the receipt, all in one transaction.
 *
 * <p>Lock order: the branch's cash first, then the payment or withdrawal. The branch lock also makes a repeated request
 * find the record of the first.
 */
@Service
public class CashDeskService {

	private static final String ENTITY = "INVESTOR_CASH";
	private static final int WAITING_LIMIT = 200;

	/**
	 * Everything the desk can do, per branch. {@code early}: a withdrawal that is not to be paid yet, shown only to who may
	 * move it to another branch.
	 */
	private static final String WAITING = """
			SELECT * FROM (
			  SELECT 'INVESTOR_IN' AS kind, p.id, p.provider_reference AS reference, o.order_number AS document, p.user_id,
			         p.amount, p.created_at AS since, b.id AS branch_id,
			         CASE WHEN p.collect_branch_id IS NULL THEN 'Taken at the office; finance confirms it under Payments'
			              WHEN NOT (b.active AND b.cash_collections) THEN 'This branch no longer takes cash: Head Office must move this to another branch'
			         END AS blocked, FALSE AS early
			  FROM payments p JOIN orders o ON o.id = p.order_id AND o.status = 'PENDING_PAYMENT' AND o.expires_at > ?
			  JOIN branches b ON b.id = coalesce(p.collect_branch_id, (SELECT id FROM branches WHERE head_office))
			  WHERE p.method = 'OFFICE_CASH' AND p.status = 'PENDING' AND p.receipt_number IS NULL
			  UNION ALL
			  SELECT 'INVESTOR_OUT', w.id, w.reference, NULL, w.user_id, w.net_amount, w.status_changed_at, b.id,
			         CASE WHEN w.status = 'FAILED' THEN 'The payment failed: finance settles it under Withdrawals'
			              WHEN NOT (w.status = 'PROCESSING' OR (w.status = 'APPROVED' AND w.origin = 'REQUESTED')) THEN 'Not approved for payment yet'
			              WHEN w.payout_branch_id IS NULL THEN 'Paid at the office; finance records it under Withdrawals'
			              WHEN NOT (b.active AND b.cash_payouts) THEN 'This branch no longer pays cash: Head Office must move this to another branch' END,
			         NOT (w.status = 'PROCESSING' OR (w.status = 'APPROVED' AND w.origin = 'REQUESTED'))
			  FROM withdrawals w JOIN branches b ON b.id = coalesce(w.payout_branch_id, (SELECT id FROM branches WHERE head_office))
			  WHERE w.payout_method = 'OFFICE_CASH'
			    AND (w.status = 'PROCESSING' OR (w.status = 'APPROVED' AND w.origin = 'REQUESTED')
			         OR (w.payout_branch_id IS NOT NULL AND w.status NOT IN ('PAID', 'RETURNED', 'REJECTED', 'CANCELLED')))
			  UNION ALL
			  SELECT 'INVESTOR_REFUND', p.id, p.provider_reference, p.receipt_number, p.user_id, p.amount, p.settled_at,
			         p.cash_branch_id, CASE WHEN p.refund_authorized_by IS NULL THEN 'Waiting for Head Office to approve the refund' END, FALSE
			  FROM payments p WHERE p.status = 'REFUND_REQUIRED' AND p.cash_branch_id IS NOT NULL) d
			JOIN users u ON u.id = d.user_id WHERE d.branch_id = ?
			""";

	private static final String RECORDS = """
			SELECT c.*, b.name AS branch_name, u.user_number, u.first_name, u.last_name, w.reference AS withdrawal_reference,
			       o.order_number, trim(coalesce(s.first_name, '') || ' ' || coalesce(s.last_name, '')) AS by_name
			FROM investor_cash c JOIN branches b ON b.id = c.branch_id JOIN users u ON u.id = c.user_id
			JOIN users s ON s.id = c.recorded_by LEFT JOIN withdrawals w ON w.id = c.withdrawal_id
			LEFT JOIN payments p ON p.id = c.payment_id LEFT JOIN orders o ON o.id = p.order_id
			""";

	private final JdbcTemplate jdbc;
	private final CashBook book;
	private final BranchCashService branches;
	private final BranchAccess access;
	private final PaymentService payments;
	private final WithdrawalPaymentService withdrawalPayments;
	private final PayoutBatchService payouts;
	private final AuditService audit;
	private final ReportRenderer renderer;
	private final MoneyProperties money;
	private final DisplayTimeZone zone;
	private final Clock clock;

	public CashDeskService(JdbcTemplate jdbc, CashBook book, BranchCashService branches, BranchAccess access,
			PaymentService payments, WithdrawalPaymentService withdrawalPayments, PayoutBatchService payouts, AuditService audit,
			ReportRenderer renderer, MoneyProperties money, DisplayTimeZone zone, Clock clock) {
		this.jdbc = jdbc;
		this.book = book;
		this.branches = branches;
		this.access = access;
		this.payments = payments;
		this.withdrawalPayments = withdrawalPayments;
		this.payouts = payouts;
		this.audit = audit;
		this.renderer = renderer;
		this.money = money;
		this.zone = zone;
		this.clock = clock;
	}

	public record Receipt(String filename, byte[] content) {
	}

	// ------------------------------------------------------------------------------------------ looking

	@Transactional(readOnly = true)
	public List<DeskItem> waiting(AuthenticatedUser viewer, UUID branchId, String q) {
		requireSeen(viewer, branchId);
		String like = q == null || q.isBlank() ? null
				: "%" + q.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		Long number = q == null ? null : UserCodes.parse(q.strip().toUpperCase(Locale.ROOT)).orElse(null);
		Money available = book.available(branchId);
		boolean mayMove = viewer.hasPermission(PermissionCode.BRANCH_CASH_APPROVE.name()) && access.limitOf(viewer) == null;
		return jdbc.query(WAITING + """
				AND (NOT d.early OR ?) AND (CAST(? AS text) IS NULL OR lower(d.reference) LIKE ? OR lower(d.document) LIKE ? OR u.user_number = ?
				     OR lower(u.first_name || ' ' || u.last_name) LIKE ?)
				ORDER BY d.since, d.id LIMIT ?""", (rs, i) -> {
			Kind kind = Kind.valueOf(rs.getString("kind"));
			Money amount = money(rs.getBigDecimal("amount"));
			String blocked = rs.getString("blocked");
			if (blocked == null && kind != Kind.INVESTOR_IN && amount.isGreaterThan(available)) {
				blocked = "Not enough cash at the branch";
			}
			return new DeskItem(kind, rs.getObject("id", UUID.class), rs.getString("reference"), rs.getString("document"),
					rs.getObject("user_id", UUID.class), code(rs), name(rs), MoneyResponse.from(amount),
					rs.getTimestamp("since").toInstant(), blocked);
		}, now(), branchId, mayMove, like, like, like, number, like, WAITING_LIMIT);
	}

	@Transactional(readOnly = true)
	public Page<DeskRecord> records(AuthenticatedUser viewer, UUID branchId, Pageable pageable) {
		requireSeen(viewer, branchId);
		Long total = jdbc.queryForObject("SELECT count(*) FROM investor_cash WHERE branch_id = ?", Long.class, branchId);
		return new PageImpl<>(jdbc.query(RECORDS + " WHERE c.branch_id = ? ORDER BY c.recorded_at DESC, c.id LIMIT ? OFFSET ?",
				(rs, i) -> toRecord(rs), branchId, pageable.getPageSize(), pageable.getOffset()), pageable, total == null ? 0 : total);
	}

	@Transactional
	public Receipt receipt(AuthenticatedUser viewer, UUID recordId) {
		Set<UUID> limit = access.limitOf(viewer);
		DeskRecord r = jdbc.query(RECORDS + " WHERE c.id = ?", (rs, i) -> limit == null
				|| limit.contains(rs.getObject("branch_id", UUID.class)) ? toRecord(rs) : null, recordId).stream()
			.filter(Objects::nonNull).findFirst().orElseThrow(() -> new ResourceNotFoundException("Receipt", recordId));
		String title = switch (r.kind()) {
			case INVESTOR_IN -> "Cash received";
			case INVESTOR_OUT -> "Cash paid";
			default -> "Cash handed back";
		};
		List<Row> details = new ArrayList<>(List.of(Row.of("Receipt", r.reference(), "", ""),
				Row.of("Branch", r.branch(), "", ""), Row.of("Investor", r.investor(), r.investorCode(), ""),
				Row.of(r.kind() == Kind.INVESTOR_OUT ? "Withdrawal" : "Order", r.document(), "", ""),
				Row.of("Date", DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH).withZone(zone.zone()).format(r.at()),
						"", ""), Row.of("Recorded by", r.by(), "", "")));
		if (r.identity() != null) {
			details.add(Row.of("Identity shown", r.identity().name().replace('_', ' ').toLowerCase(Locale.ROOT), "", ""));
		}
		Money amount = Money.of(r.amount().amount(), r.amount().currency());
		ReportDocument document = new ReportDocument(title, r.reference(), "cash-receipt-" + r.reference(), clock.instant(),
				List.of(new ReportDocument.Section("Details", List.of("", "", "", ""), details),
						new ReportDocument.Section("Amount", List.of("", "", "", "Amount"),
								List.of(Row.total(title, "", "", amount.display()))),
						new ReportDocument.Section("Signatures", List.of("Investor", "", "", "For the company"),
								List.of(Row.of(" ", "", "", " ")))),
				(r.kind() == Kind.INVESTOR_IN ? "This confirms the cash was received. The investment starts once Head Office confirms "
						+ "the payment. " : "") + "Times are in " + zone.longName() + ".");
		return new Receipt(document.filename(), renderer.pdf(document));
	}

	// ------------------------------------------------------------------------------------------ doing

	@Transactional
	public DeskRecord take(AuthenticatedUser actor, UUID branchId, UUID paymentId, TakeCashRequest r) {
		requireServes(actor, branchId);
		book.lock(branchId);
		DeskRecord earlier = earlier("payment_id", paymentId, Kind.INVESTOR_IN, actor);
		if (earlier != null) {
			return earlier;
		}
		UUID investor = investorOf("payments", paymentId, "Payment");
		requireHere(actor, branchId, investor, Kind.INVESTOR_IN, paymentId);
		Money amount = money(r.amount());
		requireWithinDay(branchId, investor, Kind.INVESTOR_IN, amount);
		String reference = reference("CR");
		payments.takeCash(actor.userId(), paymentId, branchId, reference, amount);
		return record(actor, Kind.INVESTOR_IN, reference, branchId, investor, paymentId, null, amount, null, r.note(),
				AuditAction.INVESTOR_CASH_RECEIVED);
	}

	/**
	 * Pays a withdrawal in cash. Its status is read again under its lock, so one that is no longer approved, or already
	 * paid, is refused; the amount and the investor are the withdrawal's own.
	 */
	@Transactional
	public DeskRecord pay(AuthenticatedUser actor, UUID branchId, UUID withdrawalId, HandOverRequest r) {
		requireServes(actor, branchId);
		book.lock(branchId);
		DeskRecord earlier = earlier("withdrawal_id", withdrawalId, Kind.INVESTOR_OUT, actor);
		if (earlier != null) {
			return earlier;
		}
		UUID investor = investorOf("withdrawals", withdrawalId, "Withdrawal");
		requireHere(actor, branchId, investor, Kind.INVESTOR_OUT, withdrawalId);
		if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT status = 'ACTIVE' FROM users WHERE id = ?", Boolean.class, investor))) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"This investor's account is not active: ask Head Office before paying");
		}
		Map<String, Object> w = jdbc.queryForMap("SELECT status, net_amount, payout_method FROM withdrawals WHERE id = ?", withdrawalId);
		if (!"OFFICE_CASH".equals(w.get("payout_method"))) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "This withdrawal is not paid in cash");
		}
		Money amount = money((BigDecimal) w.get("net_amount"));
		requireAvailable(branchId, amount);
		requireWithinDay(branchId, investor, Kind.INVESTOR_OUT, amount);
		if ("APPROVED".equals(w.get("status"))) {
			withdrawalPayments.initiate(actor.userId(), List.of(withdrawalId));
		}
		String reference = reference("CP");
		payouts.paidByBranch(actor.userId(), withdrawalId, reference);
		return record(actor, Kind.INVESTOR_OUT, reference, branchId, investor, null, withdrawalId, amount, r.identity(), r.note(),
				AuditAction.INVESTOR_CASH_PAID);
	}

	/** Hands back the cash of a refused payment, from the branch that took it, wherever the investor belongs now. */
	@Transactional
	public DeskRecord handBack(AuthenticatedUser actor, UUID branchId, UUID paymentId, HandOverRequest r) {
		requireServes(actor, branchId);
		book.lock(branchId);
		DeskRecord earlier = earlier("payment_id", paymentId, Kind.INVESTOR_REFUND, actor);
		if (earlier != null) {
			return earlier;
		}
		List<Map<String, Object>> found = jdbc.queryForList(
				"SELECT user_id, amount FROM payments WHERE id = ? AND cash_branch_id = ?", paymentId, branchId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("Payment", paymentId);
		}
		UUID investor = (UUID) found.getFirst().get("user_id");
		requireNotSelf(actor, investor);
		Money amount = money((BigDecimal) found.getFirst().get("amount"));
		requireAvailable(branchId, amount);
		String reference = reference("RF");
		payments.handBackCash(actor.userId(), paymentId, reference);
		return record(actor, Kind.INVESTOR_REFUND, reference, branchId, investor, paymentId, null, amount, r.identity(), r.note(),
				AuditAction.INVESTOR_CASH_REFUNDED);
	}

	/**
	 * Head Office has another branch take or pay this cash, before it changes hands. Moved to Head Office while its own desk
	 * does not do this, it follows the office's procedure: finance records it.
	 */
	@Transactional
	public void move(AuthenticatedUser actor, UUID branchId, Kind kind, UUID id, MoveRequest r) {
		access.requireHeadOffice(actor);
		requireSeen(actor, branchId);
		requireSeen(actor, r.branchId());
		boolean in = kind == Kind.INVESTOR_IN;
		book.lock(branchId, r.branchId());
		UUID headOffice = jdbc.queryForObject("SELECT id FROM branches WHERE head_office", UUID.class);
		boolean does = does(r.branchId(), in);
		if (!does && !r.branchId().equals(headOffice)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "That branch does not " + (in ? "take" : "pay")
					+ " investors' cash: switch it on in its settings first");
		}
		List<Map<String, Object>> found = jdbc.queryForList("SELECT user_id, " + (in ? "provider_reference" : "reference")
				+ " AS reference, " + branchColumn(in) + " AS stored, " + (in ? "status = 'PENDING' AND receipt_number IS NULL"
						: "status NOT IN ('PAID', 'RETURNED', 'REJECTED', 'CANCELLED')") + " AS waiting FROM " + table(in)
				+ " WHERE id = ? AND " + (in ? "method" : "payout_method") + " = 'OFFICE_CASH' AND coalesce(" + branchColumn(in)
				+ ", ?) = ? FOR UPDATE", id, headOffice, branchId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException(in ? "Payment" : "Withdrawal", id);
		}
		if (!Boolean.TRUE.equals(found.getFirst().get("waiting"))) {
			throw new BusinessException(ErrorCode.CONFLICT, "This is no longer waiting for cash; reload the page");
		}
		requireNotSelf(actor, (UUID) found.getFirst().get("user_id"));
		// Not simply the same branch: cash left at Head Office's desk when it was switched off can go to the office procedure.
		UUID target = does ? r.branchId() : null;
		if (Objects.equals(target, found.getFirst().get("stored"))) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "It is already at this branch: choose another");
		}
		jdbc.update("UPDATE " + table(in) + " SET " + branchColumn(in) + " = ?, version = version + 1 WHERE id = ?",
				target, id);
		audit.record(AuditRecord.of(actor.userId(), AuditAction.INVESTOR_CASH_MOVED, in ? "PAYMENT" : "WITHDRAWAL", id)
			.withOldValue(Map.of("branch", branchName(branchId)))
			.withNewValue(Map.of("branch", branchName(r.branchId()), "reference", found.getFirst().get("reference"), "reason",
					r.reason().strip())));
	}

	private String branchName(UUID branchId) {
		return jdbc.queryForObject("SELECT name FROM branches WHERE id = ?", String.class, branchId);
	}

	// ------------------------------------------------------------------------------------------ rules

	private void requireSeen(AuthenticatedUser viewer, UUID branchId) {
		Set<UUID> limit = access.limitOf(viewer);
		if ((limit != null && !limit.contains(branchId)) || !Boolean.TRUE.equals(
				jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM branches WHERE id = ?)", Boolean.class, branchId))) {
			throw new ResourceNotFoundException("Branch", branchId);
		}
	}

	private void requireServes(AuthenticatedUser actor, UUID branchId) {
		requireSeen(actor, branchId);
		if (!branches.serves(actor, branchId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "Only the branch's own employees handle its investors' cash");
		}
	}

	/** This branch is the one that handles it, and it does this now. The caller holds the branch's lock, so it stays so. */
	private void requireHere(AuthenticatedUser actor, UUID branchId, UUID investor, Kind kind, UUID id) {
		boolean in = kind == Kind.INVESTOR_IN;
		if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT coalesce(" + branchColumn(in) + " = ?, false) FROM " + table(in)
				+ " WHERE id = ?", Boolean.class, branchId, id))) {
			throw new ResourceNotFoundException(in ? "Payment" : "Withdrawal", id);
		}
		if (!does(branchId, in)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Head Office has not switched this on for the branch");
		}
		requireNotSelf(actor, investor);
	}

	private boolean does(UUID branchId, boolean in) {
		return Boolean.TRUE.equals(jdbc.queryForObject("SELECT active AND " + (in ? "cash_collections" : "cash_payouts")
				+ " FROM branches WHERE id = ?", Boolean.class, branchId));
	}

	private static String table(boolean in) {
		return in ? "payments" : "withdrawals";
	}

	private static String branchColumn(boolean in) {
		return in ? "collect_branch_id" : "payout_branch_id";
	}

	private static void requireNotSelf(AuthenticatedUser actor, UUID investor) {
		if (actor.userId().equals(investor)) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "Someone else must handle your own cash");
		}
	}

	private UUID investorOf(String table, UUID id, String what) {
		return jdbc.queryForList("SELECT user_id FROM " + table + " WHERE id = ?", UUID.class, id).stream().findFirst()
			.orElseThrow(() -> new ResourceNotFoundException(what, id));
	}

	private void requireAvailable(UUID branchId, Money amount) {
		Money available = book.available(branchId);
		if (amount.isGreaterThan(available)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "The branch has " + available.display()
					+ " it can pay out: ask Head Office for cash first");
		}
	}

	/**
	 * The most cash per investor in a day, whichever branches it changes hands at. The investor's own lock, taken after the
	 * branch's, makes two branches serving them at the same moment count each other.
	 */
	private void requireWithinDay(UUID branchId, UUID investor, Kind kind, Money amount) {
		Money limit = money(jdbc.queryForObject("SELECT investor_daily_cash_limit FROM branches WHERE id = ?", BigDecimal.class,
				branchId));
		jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "investor_cash:" + investor);
		Instant midnight = book.today().atStartOfDay(zone.zone()).toInstant();
		Money today = money(jdbc.queryForObject("""
				SELECT coalesce(sum(amount), 0) FROM investor_cash WHERE user_id = ? AND kind = ? AND recorded_at >= ?""",
				BigDecimal.class, investor, kind.name(), Timestamp.from(midnight)));
		if (today.plus(amount).isGreaterThan(limit)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "The limit is " + limit.display()
					+ " in cash per investor in a day" + (today.isZero() ? "" : ", and " + today.display() + " is already used"));
		}
	}

	// ------------------------------------------------------------------------------------------ internal

	/** What this person already recorded for it (a repeated request); refused when someone else did it. */
	private DeskRecord earlier(String column, UUID id, Kind kind, AuthenticatedUser actor) {
		List<UUID> by = jdbc.queryForList("SELECT recorded_by FROM investor_cash WHERE " + column + " = ? AND kind = ?", UUID.class,
				id, kind.name());
		if (by.isEmpty()) {
			return null;
		}
		if (!by.getFirst().equals(actor.userId())) {
			throw new BusinessException(ErrorCode.CONFLICT, "Someone else already did this; reload the page");
		}
		return jdbc.queryForObject(RECORDS + " WHERE c." + column + " = ? AND c.kind = ?", (rs, i) -> toRecord(rs), id, kind.name());
	}

	private String reference(String prefix) {
		return prefix + "-" + jdbc.queryForObject("SELECT nextval('investor_cash_number_seq')", Long.class);
	}

	private DeskRecord record(AuthenticatedUser actor, Kind kind, String reference, UUID branchId, UUID investor, UUID paymentId,
			UUID withdrawalId, Money amount, Identity identity, String note, AuditAction action) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO investor_cash (id, reference, kind, branch_id, user_id, payment_id, withdrawal_id, amount, currency,
				                           identity_document, note, recorded_by, recorded_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", id, reference, kind.name(), branchId, investor, paymentId,
				withdrawalId, amount.amount(), amount.currency().getCurrencyCode(), identity == null ? null : identity.name(),
				note == null || note.isBlank() ? null : note.strip(), actor.userId(), now());
		DeskRecord done = jdbc.queryForObject(RECORDS + " WHERE c.id = ?", (rs, i) -> toRecord(rs), id);
		book.add(branchId, kind, kind == Kind.INVESTOR_IN, amount, reference,
				done.investor() + " (" + done.investorCode() + "), " + done.document(), id, actor.userId());
		audit.record(AuditRecord.of(actor.userId(), action, ENTITY, id).withNewValue(Map.of("reference", reference, "branch",
				done.branch(), "document", String.valueOf(done.document()), "amount", amount.toString())));
		return done;
	}

	private DeskRecord toRecord(ResultSet rs) throws SQLException {
		String identity = rs.getString("identity_document");
		String withdrawal = rs.getString("withdrawal_reference");
		return new DeskRecord(rs.getObject("id", UUID.class), rs.getString("reference"), Kind.valueOf(rs.getString("kind")),
				rs.getString("branch_name"), rs.getObject("user_id", UUID.class), code(rs), name(rs),
				withdrawal == null ? rs.getString("order_number") : withdrawal, MoneyResponse.from(money(rs.getBigDecimal("amount"))),
				identity == null ? null : Identity.valueOf(identity), rs.getString("note"), rs.getString("by_name"),
				rs.getTimestamp("recorded_at").toInstant());
	}

	private static String code(ResultSet rs) throws SQLException {
		return UserCodes.format(rs.getLong("user_number"));
	}

	private static String name(ResultSet rs) throws SQLException {
		return (rs.getString("first_name") + " " + rs.getString("last_name")).strip();
	}

	private Money money(BigDecimal amount) {
		return Money.of(amount, money.defaultCurrency());
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

}
