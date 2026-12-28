package com.sealease.backend.branchcash;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.branch.service.InvestorCashBranches;
import com.sealease.backend.branchcash.BranchCash.Action;
import com.sealease.backend.branchcash.BranchCash.BankAccount;
import com.sealease.backend.branchcash.BranchCash.Book;
import com.sealease.backend.branchcash.BranchCash.Category;
import com.sealease.backend.branchcash.BranchCash.Destination;
import com.sealease.backend.branchcash.BranchCash.Kind;
import com.sealease.backend.branchcash.BranchCash.Line;
import com.sealease.backend.branchcash.BranchCash.Movement;
import com.sealease.backend.branchcash.BranchCash.MovementRequest;
import com.sealease.backend.branchcash.BranchCash.Position;
import com.sealease.backend.branchcash.BranchCash.ResolveRequest;
import com.sealease.backend.branchcash.BranchCash.SendRequest;
import com.sealease.backend.branchcash.BranchCash.SettingsRequest;
import com.sealease.backend.branchcash.BranchCash.Status;
import com.sealease.backend.branchcash.BranchCash.Step;
import com.sealease.backend.branchcash.BranchCash.Total;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.money.MoneyProperties;
import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.ledger.service.AccountType;
import com.sealease.backend.ledger.service.LedgerService;
import com.sealease.backend.ledger.service.Posting;
import com.sealease.backend.ledger.service.TransactionType;
import com.sealease.backend.permission.PermissionCode;
import com.sealease.backend.security.AuthenticatedUser;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Physical cash at branches. A branch keeps its own cash: it asks for more, sends it on, pays it into the bank and spends
 * it. Head Office approves everything except bank deposits, which it confirms once they reach the account, and handles
 * only its own office's cash. Whoever asks does not approve, whoever approves does not send, and whoever sends does not
 * count (the database checks this too). Cash that has left and is not counted in yet is in transit; a count that differs
 * stays there until Head Office settles it.
 *
 * <p>Every change goes in the branch's {@link CashBook} and the central ledger in one transaction.
 */
@Service
public class BranchCashService {

	private static final String ENTITY = "CASH_MOVEMENT";

	private static final String NAME = "trim(coalesce(%1$s.first_name, '') || ' ' || coalesce(%1$s.last_name, '')) AS %2$s";
	private static final String MOVEMENTS = "SELECT m.*, fb.name AS from_branch, tb.name AS to_branch, "
			+ "fa.bank_name || ' •••• ' || right(fa.account_number, 4) AS from_bank, "
			+ "ta.bank_name || ' •••• ' || right(ta.account_number, 4) AS to_bank, "
			+ NAME.formatted("ru", "requested_name") + ", " + NAME.formatted("du", "decided_name") + ", "
			+ NAME.formatted("su", "sent_name") + ", " + NAME.formatted("cu", "counted_name") + ", "
			+ NAME.formatted("xu", "resolved_name") + """
			 FROM cash_movements m
			LEFT JOIN branches fb ON fb.id = m.from_branch_id LEFT JOIN branches tb ON tb.id = m.to_branch_id
			LEFT JOIN company_bank_accounts fa ON fa.id = m.from_bank_account_id
			LEFT JOIN company_bank_accounts ta ON ta.id = m.to_bank_account_id
			JOIN users ru ON ru.id = m.requested_by LEFT JOIN users du ON du.id = m.decided_by
			LEFT JOIN users su ON su.id = m.sent_by LEFT JOIN users cu ON cu.id = m.counted_by
			LEFT JOIN users xu ON xu.id = m.resolved_by
			""";

	private final JdbcTemplate jdbc;
	private final CashBook book;
	private final LedgerService ledger;
	private final BranchAccess access;
	private final AuditService audit;
	private final MoneyProperties money;
	private final Clock clock;

	public BranchCashService(JdbcTemplate jdbc, CashBook book, LedgerService ledger, BranchAccess access, AuditService audit,
			MoneyProperties money, Clock clock) {
		this.jdbc = jdbc;
		this.book = book;
		this.ledger = ledger;
		this.access = access;
		this.audit = audit;
		this.money = money;
		this.clock = clock;
	}

	/** Who is asking: the branches they see ({@code null}: all), and whose cash they handle. */
	private record Viewer(AuthenticatedUser user, Set<UUID> limit, UUID headOffice) {

		boolean may(PermissionCode permission) {
			return user.hasPermission(permission.name());
		}

		boolean sees(UUID branchId) {
			return limit == null || (branchId != null && limit.contains(branchId));
		}

		boolean handles(UUID branchId) {
			return works(PermissionCode.BRANCH_CASH_MANAGE, branchId);
		}

		/** Head Office employees never act for a branch, only for their own office. */
		boolean works(PermissionCode permission, UUID branchId) {
			return branchId != null && may(permission)
					&& (limit == null ? branchId.equals(headOffice) : limit.contains(branchId));
		}
	}

	/** Whether they count this branch's cash and close its day. */
	boolean closes(AuthenticatedUser user, UUID branchId) {
		return viewer(user).works(PermissionCode.BRANCH_DAY_CLOSE, branchId);
	}

	/** Whether they take and pay investors' cash at this branch. */
	boolean serves(AuthenticatedUser user, UUID branchId) {
		return viewer(user).works(PermissionCode.BRANCH_CASH_DESK, branchId);
	}

	private Viewer viewer(AuthenticatedUser user) {
		return new Viewer(user, access.limitOf(user),
				jdbc.queryForObject("SELECT id FROM branches WHERE head_office", UUID.class));
	}

	// ------------------------------------------------------------------------------------------ looking

	@Transactional(readOnly = true)
	public List<Position> positions(AuthenticatedUser user) {
		Viewer viewer = viewer(user);
		return jdbc.queryForList("SELECT id FROM branches ORDER BY head_office DESC, active DESC, name", UUID.class).stream()
			.filter(viewer::sees).map(id -> position(viewer, id)).toList();
	}

	@Transactional(readOnly = true)
	public Book book(AuthenticatedUser user, UUID branchId, LocalDate chosen) {
		Viewer viewer = viewer(user);
		requireSeen(viewer, branchId);
		LocalDate today = book.today();
		LocalDate day = chosen == null || chosen.isAfter(today) ? today : chosen;
		Money opening = money(jdbc.queryForObject("""
				SELECT coalesce((SELECT balance_after FROM branch_cash_entries WHERE branch_id = ? AND day < ?
				                 ORDER BY seq DESC LIMIT 1), 0)""", BigDecimal.class, branchId, day));
		List<Total> totals = new ArrayList<>();
		Money[] sums = { zero(), zero() };
		jdbc.query("""
				SELECT kind, cash_in, sum(amount) AS amount FROM branch_cash_entries WHERE branch_id = ? AND day = ?
				GROUP BY kind, cash_in ORDER BY cash_in DESC, kind""", rs -> {
			Money amount = money(rs.getBigDecimal("amount"));
			boolean in = rs.getBoolean("cash_in");
			sums[in ? 0 : 1] = sums[in ? 0 : 1].plus(amount);
			totals.add(new Total(Kind.valueOf(rs.getString("kind")), in, MoneyResponse.from(amount)));
		}, branchId, day);
		List<Line> lines = jdbc.query("SELECT e.*, " + NAME.formatted("u", "by_name")
				+ " FROM branch_cash_entries e JOIN users u ON u.id = e.created_by WHERE e.branch_id = ? AND e.day = ? ORDER BY e.seq",
				(rs, i) -> new Line(rs.getObject("id", UUID.class), Kind.valueOf(rs.getString("kind")), rs.getBoolean("cash_in"),
						response(rs, "amount"), response(rs, "balance_after"), rs.getString("reference"),
						rs.getString("particulars"), rs.getString("by_name"), rs.getTimestamp("created_at").toInstant()),
				branchId, day);
		return new Book(position(viewer, branchId), day, today, MoneyResponse.from(opening), MoneyResponse.from(sums[0]),
				MoneyResponse.from(sums[1]), MoneyResponse.from(opening.plus(sums[0]).minus(sums[1])), totals, lines);
	}

	@Transactional(readOnly = true)
	public Page<Movement> movements(AuthenticatedUser user, boolean open, UUID branchId, Pageable pageable) {
		Viewer viewer = viewer(user);
		Set<UUID> limit = access.limitOf(user, branchId);
		List<Object> args = new ArrayList<>();
		String where = " WHERE m.closed_at IS " + (open ? "NULL" : "NOT NULL");
		if (limit != null) {
			UUID[] ids = limit.toArray(UUID[]::new);
			where += " AND (m.from_branch_id = ANY (?) OR m.to_branch_id = ANY (?))";
			args.add(ids);
			args.add(ids);
		}
		Long total = jdbc.queryForObject("SELECT count(*) FROM cash_movements m" + where, Long.class, args.toArray());
		args.add(pageable.getPageSize());
		args.add(pageable.getOffset());
		List<Movement> rows = jdbc.query(MOVEMENTS + where + " ORDER BY "
				+ (open ? "m.requested_at, m.id" : "m.closed_at DESC, m.id") + " LIMIT ? OFFSET ?",
				(rs, i) -> movement(rs, viewer), args.toArray());
		return new PageImpl<>(rows, pageable, total == null ? 0 : total);
	}

	@Transactional(readOnly = true)
	public List<BankAccount> bankAccounts() {
		return jdbc.query("""
				SELECT id, bank_name || ' •••• ' || right(account_number, 4) || ' (' || account_name || ')' AS label
				FROM company_bank_accounts WHERE active ORDER BY label""",
				(rs, i) -> new BankAccount(rs.getObject("id", UUID.class), rs.getString("label")));
	}

	@Transactional(readOnly = true)
	public List<Destination> destinations() {
		return jdbc.query("SELECT id, name FROM branches WHERE active ORDER BY head_office DESC, name",
				(rs, i) -> new Destination(rs.getObject("id", UUID.class), rs.getString("name")));
	}

	// ------------------------------------------------------------------------------------------ asking

	/**
	 * Asks Head Office to approve a movement of the actor's own branch's cash. A bank deposit has already been made: it
	 * leaves the book now and is in transit until accounts find it in the bank.
	 */
	@Transactional
	public Movement request(AuthenticatedUser actor, String key, MovementRequest r) {
		Viewer viewer = viewer(actor);
		requireSeen(viewer, r.branchId());
		if (!viewer.handles(r.branchId())) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "Only the branch's own employees handle its cash");
		}
		// First, so a request repeated at the same moment waits and then finds the one already made.
		book.lock(r.branchId());
		List<UUID> earlier = jdbc.queryForList("SELECT id FROM cash_movements WHERE requested_by = ? AND idempotency_key = ?",
				UUID.class, actor.userId(), key);
		if (!earlier.isEmpty()) {
			return load(earlier.getFirst(), viewer);
		}
		UUID other = r.kind() == Kind.TRANSFER ? r.otherBranchId() : null;
		UUID bank = r.kind() == Kind.BANK_DEPOSIT ? r.bankAccountId() : null;
		Category category = r.kind() == Kind.EXPENSE ? r.category() : null;
		boolean incoming = r.kind() == Kind.FUNDING || (r.kind() == Kind.ADJUSTMENT && Boolean.TRUE.equals(r.cashIn()));
		String slip = blankToNull(r.reference());
		requireActive(r.branchId());
		switch (r.kind()) {
			case FUNDING -> requireLimit(r.branchId());
			case TRANSFER -> {
				if (other == null || other.equals(r.branchId())) {
					throw invalid("Choose the branch the cash goes to");
				}
				requireActive(other);
				requireLimit(other);
			}
			case BANK_DEPOSIT -> {
				requireBankAccount(bank);
				require(slip, "Enter the deposit slip number");
				requireNewSlip("to_bank_account_id", bank, slip);
			}
			case EXPENSE -> {
				if (category == null) {
					throw invalid("Choose what the expense is for");
				}
			}
			case ADJUSTMENT -> {
				if (r.cashIn() == null) {
					throw invalid("Choose whether cash is added or removed");
				}
			}
			case INVESTOR_IN, INVESTOR_OUT, INVESTOR_REFUND -> throw invalid("Investors' cash is recorded at the cash desk");
		}
		Money amount = money(r.amount());
		if (!incoming && r.kind() != Kind.ADJUSTMENT) {
			requireFree(r.branchId(), amount);
		}
		boolean deposit = r.kind() == Kind.BANK_DEPOSIT;
		UUID id = UUID.randomUUID();
		Timestamp now = now();
		int added = jdbc.update("""
				INSERT INTO cash_movements (id, kind, status, from_branch_id, to_branch_id, to_bank_account_id, amount, currency,
				                            category, reason, idempotency_key, requested_by, requested_at, sent_by, sent_at,
				                            sent_reference)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (requested_by, idempotency_key) DO NOTHING""", id, r.kind().name(),
				(deposit ? Status.IN_TRANSIT : Status.REQUESTED).name(), incoming ? null : r.branchId(),
				incoming ? r.branchId() : other, bank, amount.amount(), amount.currency().getCurrencyCode(),
				category == null ? null : category.name(), r.reason().strip(), key, actor.userId(), now,
				deposit ? actor.userId() : null, deposit ? now : null, deposit ? slip : null);
		if (added == 0) {
			return load(jdbc.queryForObject("SELECT id FROM cash_movements WHERE requested_by = ? AND idempotency_key = ?",
					UUID.class, actor.userId(), key), viewer);
		}
		Movement m = load(id, viewer);
		if (deposit) {
			book.add(r.branchId(), Kind.BANK_DEPOSIT, false, amount, m.reference(), "Paid into " + m.to() + ", slip " + slip, id,
					actor.userId());
			postSent(m, amount, AccountType.BRANCH_CASH, actor);
		}
		audited(actor, deposit ? AuditAction.BRANCH_CASH_SENT : AuditAction.BRANCH_CASH_REQUESTED, m,
				Map.of("kind", m.kind(), "amount", amount.toString()));
		return m;
	}

	@Transactional
	public Movement cancel(AuthenticatedUser actor, UUID movementId) {
		Viewer viewer = viewer(actor);
		Movement m = locked(movementId, viewer, Action.CANCEL);
		jdbc.update("UPDATE cash_movements SET status = 'CANCELLED', closed_at = ? WHERE id = ?", now(), m.id());
		audited(actor, AuditAction.BRANCH_CASH_CANCELLED, m, Map.of());
		return load(m.id(), viewer);
	}

	// ------------------------------------------------------------------------------------------ deciding

	/** Promises the cash: it must be free where it leaves, and fit within the limit where it goes. */
	@Transactional
	public Movement approve(AuthenticatedUser actor, UUID movementId, String note) {
		Viewer viewer = viewer(actor);
		Movement m = locked(movementId, viewer, Action.APPROVE);
		Money amount = money(new BigDecimal(m.amount().amount()));
		book.lock(m.fromBranchId(), m.toBranchId());
		boolean correction = m.kind() == Kind.ADJUSTMENT;
		if (!correction && m.fromBranchId() != null) {
			requireFree(m.fromBranchId(), amount);
		}
		if (!correction && m.toBranchId() != null) {
			requireRoom(m.toBranchId(), amount);
		}
		jdbc.update("""
				UPDATE cash_movements SET status = ?, decided_by = ?, decided_at = ?, decision_note = ?, closed_at = ? WHERE id = ?""",
				(correction ? Status.COMPLETED : Status.APPROVED).name(), actor.userId(), now(), blankToNull(note),
				correction ? now() : null, m.id());
		if (correction) {
			boolean in = m.toBranchId() != null;
			book.add(in ? m.toBranchId() : m.fromBranchId(), Kind.ADJUSTMENT, in, amount, m.reference(), clip(m.reason()), m.id(),
					actor.userId());
			post(TransactionType.BRANCH_CASH_ADJUSTMENT, m, actor, in
					? List.of(Posting.debit(AccountType.BRANCH_CASH, null, amount), Posting.credit(AccountType.CASH_DIFFERENCES, null, amount))
					: List.of(Posting.debit(AccountType.CASH_DIFFERENCES, null, amount), Posting.credit(AccountType.BRANCH_CASH, null, amount)));
		}
		audited(actor, AuditAction.BRANCH_CASH_APPROVED, m, Map.of("amount", amount.toString()));
		return load(m.id(), viewer);
	}

	@Transactional
	public Movement reject(AuthenticatedUser actor, UUID movementId, String note) {
		require(note, "Give a reason");
		Viewer viewer = viewer(actor);
		Movement m = locked(movementId, viewer, Action.REJECT);
		jdbc.update("""
				UPDATE cash_movements SET status = 'REJECTED', decided_by = ?, decided_at = ?, decision_note = ?, closed_at = ?
				WHERE id = ?""", actor.userId(), now(), note.strip(), now(), m.id());
		audited(actor, AuditAction.BRANCH_CASH_REJECTED, m, Map.of("reason", note.strip()));
		return load(m.id(), viewer);
	}

	/** Settles a count that did not match: the receiver keeps what arrived, or the sender has it all back. */
	@Transactional
	public Movement resolve(AuthenticatedUser actor, UUID movementId, ResolveRequest r) {
		Viewer viewer = viewer(actor);
		if (!r.returned() && r.arrived() == null) {
			throw invalid("Enter how much arrived");
		}
		Movement m = locked(movementId, viewer, Action.RESOLVE);
		Money amount = money(new BigDecimal(m.amount().amount()));
		String note = r.note().strip();
		if (r.returned()) {
			jdbc.update("UPDATE cash_movements SET status = 'RETURNED', resolved_by = ?, resolved_at = ?, resolution_note = ?, closed_at = ? WHERE id = ?",
					actor.userId(), now(), note, now(), m.id());
			if (m.fromBranchId() != null) {
				book.lock(m.fromBranchId());
				book.add(m.fromBranchId(), m.kind(), true, amount, m.reference(), "Came back: " + clip(note), m.id(), actor.userId());
			}
			post(TransactionType.BRANCH_CASH_RETURNED, m, actor, List.of(
					Posting.debit(m.fromBranchId() == null ? AccountType.RENTAL_CASH : AccountType.BRANCH_CASH, null, amount),
					Posting.credit(AccountType.CASH_IN_TRANSIT, null, amount)));
		}
		else {
			jdbc.update("UPDATE cash_movements SET resolved_by = ?, resolved_at = ?, resolution_note = ? WHERE id = ?",
					actor.userId(), now(), note, m.id());
			arrive(m, amount, money(r.arrived()), actor);
		}
		audited(actor, AuditAction.BRANCH_CASH_SETTLED, m, Map.of("returned", r.returned(), "note", note));
		return load(m.id(), viewer);
	}

	/**
	 * Its limits and whether it serves investors. Changes nothing about cash already there or promised: what waits for a
	 * branch that no longer does it stays there, blocked, until Head Office moves it.
	 */
	@Transactional
	public void saveSettings(AuthenticatedUser actor, UUID branchId, SettingsRequest r) {
		access.requireHeadOffice(actor);
		requireSeen(viewer(actor), branchId);
		boolean collections = Boolean.TRUE.equals(r.collections());
		boolean payouts = Boolean.TRUE.equals(r.payouts());
		if ((collections || payouts) && (r.limit() == null || r.investorDailyLimit() == null)) {
			throw invalid("Set both limits before the branch takes or pays investors' cash");
		}
		book.lock(branchId);
		Map<String, Object> before = jdbc.queryForMap("""
				SELECT cash_limit, investor_daily_cash_limit, cash_collections, cash_payouts FROM branches WHERE id = ?""", branchId);
		jdbc.update("""
				UPDATE branches SET cash_limit = ?, investor_daily_cash_limit = ?, cash_collections = ?, cash_payouts = ?
				WHERE id = ?""", r.limit(), r.investorDailyLimit(), collections, payouts, branchId);
		audit.record(AuditRecord.of(actor.userId(), AuditAction.BRANCH_CASH_LIMIT_CHANGED, "BRANCH", branchId)
			.withOldValue(settings(before.get("cash_limit"), before.get("investor_daily_cash_limit"),
					before.get("cash_collections"), before.get("cash_payouts")))
			.withNewValue(settings(r.limit(), r.investorDailyLimit(), collections, payouts)));
	}

	private static Map<String, Object> settings(Object limit, Object investorDailyLimit, Object collections, Object payouts) {
		return Map.of("limit", String.valueOf(limit), "investorDailyLimit", String.valueOf(investorDailyLimit), "collections",
				collections, "payouts", payouts);
	}

	// ------------------------------------------------------------------------------------------ handling

	/** The cash leaves. An expense is then finished; anything else is in transit until it is counted. */
	@Transactional
	public Movement send(AuthenticatedUser actor, UUID movementId, SendRequest r) {
		Viewer viewer = viewer(actor);
		Movement m = locked(movementId, viewer, Action.SEND, Action.PAY);
		Money amount = money(new BigDecimal(m.amount().amount()));
		String reference = blankToNull(r.reference());
		boolean expense = m.kind() == Kind.EXPENSE;
		UUID bank = m.kind() == Kind.FUNDING ? r.bankAccountId() : null;
		UUID from = m.kind() == Kind.FUNDING ? (bank == null ? viewer.headOffice() : null) : m.fromBranchId();
		if (bank != null) {
			requireBankAccount(bank);
			require(reference, "Enter the cheque or withdrawal number");
			requireNewSlip("from_bank_account_id", bank, reference);
		}
		else if (from.equals(m.toBranchId())) {
			throw invalid("Head Office's own cash comes from the bank: choose the account");
		}
		if (expense) {
			require(reference, "Enter the bill or voucher number");
		}
		if (from != null) {
			book.lock(from);
			if (m.kind() == Kind.FUNDING) {
				requireFree(from, amount);
			}
		}
		jdbc.update("""
				UPDATE cash_movements SET status = ?, from_branch_id = ?, from_bank_account_id = ?, sent_by = ?, sent_at = ?,
				       sent_reference = ?, closed_at = ? WHERE id = ?""",
				(expense ? Status.COMPLETED : Status.IN_TRANSIT).name(), from, bank, actor.userId(), now(), reference,
				expense ? now() : null, m.id());
		if (from != null) {
			book.add(from, m.kind(), false, amount, m.reference(), clip(expense ? m.reason() + " (bill " + reference + ")"
					: "Sent to " + m.to()), m.id(), actor.userId());
		}
		if (expense) {
			post(TransactionType.BRANCH_EXPENSE, m, actor, List.of(Posting.debit(AccountType.BRANCH_EXPENSES, null, amount),
					Posting.credit(AccountType.BRANCH_CASH, null, amount)));
		}
		else {
			postSent(m, amount, bank == null ? AccountType.BRANCH_CASH : AccountType.RENTAL_CASH, actor);
		}
		audited(actor, expense ? AuditAction.BRANCH_EXPENSE_PAID : AuditAction.BRANCH_CASH_SENT, m, Map.of("amount", amount.toString()));
		return load(m.id(), viewer);
	}

	/** What arrived, counted by someone other than the sender. Anything but the exact amount waits for Head Office. */
	@Transactional
	public Movement count(AuthenticatedUser actor, UUID movementId, BigDecimal counted, String note) {
		Viewer viewer = viewer(actor);
		Movement m = locked(movementId, viewer, Action.COUNT, Action.CONFIRM);
		Money amount = money(new BigDecimal(m.amount().amount()));
		Money arrived = money(counted);
		boolean matches = arrived.equals(amount);
		if (!matches) {
			require(note, "It should be " + amount.display() + ". Say what happened, or count again");
		}
		jdbc.update("UPDATE cash_movements SET status = ?, counted_by = ?, counted_at = ?, counted_amount = ?, count_note = ? WHERE id = ?",
				(matches ? Status.IN_TRANSIT : Status.MISMATCH).name(), actor.userId(), now(), arrived.amount(), blankToNull(note),
				m.id());
		if (matches) {
			arrive(m, amount, arrived, actor);
		}
		audited(actor, matches ? AuditAction.BRANCH_CASH_RECEIVED : AuditAction.BRANCH_CASH_MISMATCH, m,
				Map.of("sent", amount.toString(), "counted", arrived.toString()));
		return load(m.id(), viewer);
	}

	/** Books what arrived; whatever is missing or over is a cash difference in the ledger. */
	private void arrive(Movement m, Money sent, Money arrived, AuthenticatedUser actor) {
		jdbc.update("UPDATE cash_movements SET status = 'COMPLETED', arrived_amount = ?, closed_at = ? WHERE id = ?",
				arrived.amount(), now(), m.id());
		if (m.toBranchId() != null && arrived.isPositive()) {
			book.lock(m.toBranchId());
			book.add(m.toBranchId(), m.kind(), true, arrived, m.reference(), "Received from " + m.from(), m.id(), actor.userId());
		}
		List<Posting> lines = new ArrayList<>(List.of(
				Posting.debit(m.toBranchId() == null ? AccountType.RENTAL_CASH : AccountType.BRANCH_CASH, null, arrived),
				Posting.credit(AccountType.CASH_IN_TRANSIT, null, sent)));
		if (arrived.isLessThan(sent)) {
			lines.add(Posting.debit(AccountType.CASH_DIFFERENCES, null, sent.minus(arrived)));
		}
		else if (arrived.isGreaterThan(sent)) {
			lines.add(Posting.credit(AccountType.CASH_DIFFERENCES, null, arrived.minus(sent)));
		}
		post(TransactionType.BRANCH_CASH_ARRIVED, m, actor, lines);
	}

	// ------------------------------------------------------------------------------------------ rules

	/** What the viewer may do with a movement now: shown on the page, and checked again by every action. */
	private static Set<Action> allowed(Viewer v, Kind kind, Status status, UUID from, UUID to, UUID requestedBy, UUID decidedBy,
			UUID sentBy, UUID countedBy) {
		UUID me = v.user().userId();
		Set<Action> can = EnumSet.noneOf(Action.class);
		boolean approver = v.limit() == null && v.may(PermissionCode.BRANCH_CASH_APPROVE);
		switch (status) {
			case REQUESTED -> {
				if (approver && !me.equals(requestedBy)) {
					can.add(Action.APPROVE);
					can.add(Action.REJECT);
				}
				if (v.handles(asking(kind, from, to))) {
					can.add(Action.CANCEL);
				}
			}
			case APPROVED -> {
				if (approver && !me.equals(requestedBy)) {
					can.add(Action.REJECT);
				}
				if (v.handles(asking(kind, from, to))) {
					can.add(Action.CANCEL);
				}
				if (v.handles(kind == Kind.FUNDING ? v.headOffice() : from) && !me.equals(decidedBy)) {
					can.add(kind == Kind.EXPENSE ? Action.PAY : Action.SEND);
				}
			}
			case IN_TRANSIT -> {
				if (kind == Kind.BANK_DEPOSIT) {
					if (v.limit() == null && v.may(PermissionCode.BRANCH_DEPOSIT_CONFIRM) && !me.equals(sentBy)) {
						can.add(Action.CONFIRM);
					}
				}
				else if (v.handles(to) && !me.equals(sentBy)) {
					can.add(Action.COUNT);
				}
			}
			case MISMATCH -> {
				if (approver && !me.equals(sentBy) && !me.equals(countedBy)) {
					can.add(Action.RESOLVE);
				}
			}
			default -> {
			}
		}
		return can;
	}

	/** The branch that asked for it. */
	private static UUID asking(Kind kind, UUID from, UUID to) {
		return kind == Kind.FUNDING || from == null ? to : from;
	}

	/** The movement, held until the transaction ends, if the viewer may do one of these to it now. */
	private Movement locked(UUID id, Viewer viewer, Action... anyOf) {
		jdbc.queryForList("SELECT id FROM cash_movements WHERE id = ? FOR UPDATE", UUID.class, id);
		Movement m = load(id, viewer);
		for (Action action : anyOf) {
			if (m.can().contains(action)) {
				return m;
			}
		}
		boolean wrongTime = switch (anyOf[0]) {
			case APPROVE -> m.status() != Status.REQUESTED;
			case REJECT, CANCEL -> m.status() != Status.REQUESTED && m.status() != Status.APPROVED;
			case SEND, PAY -> m.status() != Status.APPROVED;
			case COUNT, CONFIRM -> m.status() != Status.IN_TRANSIT;
			case RESOLVE -> m.status() != Status.MISMATCH;
		};
		if (wrongTime) {
			throw new BusinessException(ErrorCode.CONFLICT, m.reference() + " is "
					+ m.status().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + "; reload the page");
		}
		throw new BusinessException(ErrorCode.FORBIDDEN, "Someone else must do this for " + m.reference());
	}

	private Movement load(UUID id, Viewer viewer) {
		return jdbc.query(MOVEMENTS + " WHERE m.id = ?", (rs, i) -> movement(rs, viewer), id).stream()
			.filter(m -> viewer.sees(m.fromBranchId()) || viewer.sees(m.toBranchId())).findFirst()
			.orElseThrow(() -> new ResourceNotFoundException("Cash movement", id));
	}

	private void requireSeen(Viewer viewer, UUID branchId) {
		if (!viewer.sees(branchId) || !Boolean.TRUE.equals(
				jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM branches WHERE id = ?)", Boolean.class, branchId))) {
			throw new ResourceNotFoundException("Branch", branchId);
		}
	}

	private void requireActive(UUID branchId) {
		if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM branches WHERE id = ? AND active)",
				Boolean.class, branchId))) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "That branch is not active");
		}
	}

	private void requireBankAccount(UUID id) {
		if (id == null || !Boolean.TRUE.equals(jdbc.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM company_bank_accounts WHERE id = ? AND active)", Boolean.class, id))) {
			throw invalid("Choose a company bank account");
		}
	}

	private void requireNewSlip(String side, UUID bank, String slip) {
		if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM cash_movements WHERE " + side
				+ " = ? AND lower(sent_reference) = lower(?) AND status <> 'RETURNED')", Boolean.class, bank, slip))) {
			throw new BusinessException(ErrorCode.CONFLICT, "This number is already recorded for that bank account");
		}
	}

	private Money requireLimit(UUID branchId) {
		BigDecimal limit = jdbc.queryForObject("SELECT cash_limit FROM branches WHERE id = ?", BigDecimal.class, branchId);
		if (limit == null) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"Head Office must set the branch's cash limit before cash is sent there");
		}
		return money(limit);
	}

	private void requireRoom(UUID branchId, Money amount) {
		Money limit = requireLimit(branchId);
		Money already = book.onHand(branchId).plus(book.arriving(branchId));
		if (already.plus(amount).isGreaterThan(limit)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "The branch may hold " + limit.display()
					+ " and already has or expects " + already.display());
		}
	}

	private void requireFree(UUID branchId, Money amount) {
		Money free = book.usable(branchId).minus(book.reserved(branchId)).minus(book.owed(branchId));
		if (amount.isGreaterThan(free)) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Only " + (free.isNegative() ? zero() : free).display()
					+ " of the branch's cash is free");
		}
	}

	// ------------------------------------------------------------------------------------------ internal

	private void postSent(Movement m, Money amount, AccountType source, AuthenticatedUser actor) {
		post(TransactionType.BRANCH_CASH_SENT, m, actor, List.of(Posting.debit(AccountType.CASH_IN_TRANSIT, null, amount),
				Posting.credit(source, null, amount)));
	}

	private void post(TransactionType type, Movement m, AuthenticatedUser actor, List<Posting> lines) {
		ledger.post(type, m.id().toString(), m.kind().label() + " " + m.reference(), actor.userId(), lines);
	}

	private void audited(AuthenticatedUser actor, AuditAction action, Movement m, Map<String, Object> values) {
		audit.record(AuditRecord.of(actor.userId(), action, ENTITY, m.id()).withNewValue(values));
	}

	private Position position(Viewer viewer, UUID branchId) {
		Money onHand = book.onHand(branchId);
		Money reserved = book.reserved(branchId);
		Money owed = book.owed(branchId);
		Money arriving = book.arriving(branchId);
		Money unsettled = book.unsettled(branchId);
		LocalDate closing = book.closable(branchId);
		boolean overdue = closing != null && closing.isBefore(book.today());
		return jdbc.queryForObject("""
				SELECT b.*, (SELECT count(*) FROM cash_movements m WHERE m.closed_at IS NULL
				             AND b.id IN (m.from_branch_id, m.to_branch_id)) AS open_movements,
				       """ + InvestorCashBranches.STRANDED + """
				        AS stranded
				FROM branches b WHERE b.id = ?""", (rs, i) -> {
			BigDecimal limit = rs.getBigDecimal("cash_limit");
			return new Position(branchId, rs.getString("name"), rs.getBoolean("head_office"), rs.getBoolean("active"),
					MoneyResponse.from(onHand), MoneyResponse.from(reserved), MoneyResponse.from(owed),
					MoneyResponse.from(book.usable(branchId).minus(reserved).minus(owed)),
					MoneyResponse.from(arriving), limit == null ? null : MoneyResponse.from(money(limit)),
					limit != null && onHand.isGreaterThan(money(limit)), rs.getBoolean("cash_collections"),
					rs.getBoolean("cash_payouts"), response(rs, "investor_daily_cash_limit"), rs.getLong("open_movements"),
					closing, overdue, MoneyResponse.from(unsettled), viewer.handles(branchId), viewer.works(PermissionCode.BRANCH_CASH_DESK, branchId),
					viewer.works(PermissionCode.BRANCH_DAY_CLOSE, branchId), rs.getLong("stranded"));
		}, branchId);
	}

	private Movement movement(ResultSet rs, Viewer viewer) throws SQLException {
		Kind kind = Kind.valueOf(rs.getString("kind"));
		Status status = Status.valueOf(rs.getString("status"));
		UUID from = rs.getObject("from_branch_id", UUID.class);
		UUID to = rs.getObject("to_branch_id", UUID.class);
		String category = rs.getString("category");
		return new Movement(rs.getObject("id", UUID.class), rs.getString("reference"), kind, status, from,
				from == null ? rs.getString("from_bank") : rs.getString("from_branch"), to,
				to == null ? rs.getString("to_bank") : rs.getString("to_branch"), response(rs, "amount"),
				category == null ? null : Category.valueOf(category), rs.getString("reason"), step(rs, "requested", null),
				step(rs, "decided", "decision_note"), step(rs, "sent", null), rs.getString("sent_reference"),
				step(rs, "counted", "count_note"), response(rs, "counted_amount"), step(rs, "resolved", "resolution_note"),
				response(rs, "arrived_amount"),
				allowed(viewer, kind, status, from, to, rs.getObject("requested_by", UUID.class),
						rs.getObject("decided_by", UUID.class), rs.getObject("sent_by", UUID.class),
						rs.getObject("counted_by", UUID.class)));
	}

	private static Step step(ResultSet rs, String step, String note) throws SQLException {
		Timestamp at = rs.getTimestamp(step + "_at");
		return at == null ? null : new Step(rs.getString(step + "_name"), at.toInstant(), note == null ? null : rs.getString(note));
	}

	private MoneyResponse response(ResultSet rs, String column) throws SQLException {
		BigDecimal amount = rs.getBigDecimal(column);
		return amount == null ? null : MoneyResponse.from(money(amount));
	}

	private Money money(BigDecimal amount) {
		return Money.of(amount, money.defaultCurrency());
	}

	private Money zero() {
		return Money.zero(money.defaultCurrency());
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

	private static String clip(String text) {
		return text.length() > 250 ? text.substring(0, 249) + "…" : text;
	}

	private static String blankToNull(String text) {
		return text == null || text.isBlank() ? null : text.strip();
	}

	private static void require(String text, String message) {
		if (blankToNull(text) == null) {
			throw invalid(message);
		}
	}

	private static BusinessException invalid(String message) {
		return new BusinessException(ErrorCode.VALIDATION_FAILED, message);
	}

}
