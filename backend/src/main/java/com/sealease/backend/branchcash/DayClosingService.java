package com.sealease.backend.branchcash;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.branchcash.BranchCash.Closing;
import com.sealease.backend.branchcash.BranchCash.ClosingAction;
import com.sealease.backend.branchcash.BranchCash.ClosingRequest;
import com.sealease.backend.branchcash.BranchCash.ClosingStatus;
import com.sealease.backend.branchcash.BranchCash.Step;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Closes a branch's day: the notes counted against the cash book. A closed day takes no more cash, and no cash moves on a
 * later day while a day with movements is still open. A difference never changes the book by itself: it stays open, and is
 * carried into later closings, until Head Office settles it with a correction in the book.
 */
@Service
public class DayClosingService {

	private static final String ENTITY = "BRANCH_DAY_CLOSING";

	private static final String NAME = "trim(coalesce(%1$s.first_name, '') || ' ' || coalesce(%1$s.last_name, '')) AS %2$s";
	/** {@code reopenable}: still the branch's latest closing, with no cash moved since. */
	private static final String CLOSINGS = "SELECT c.*, b.name AS branch_name, m.reference AS movement_reference, "
			+ NAME.formatted("su", "submitted_name") + ", " + NAME.formatted("du", "decided_name") + ", "
			+ NAME.formatted("ru", "reopened_name") + """
			, NOT EXISTS (SELECT 1 FROM branch_cash_entries e WHERE e.branch_id = c.branch_id AND e.seq > c.book_seq)
			  AND NOT EXISTS (SELECT 1 FROM branch_day_closings l WHERE l.branch_id = c.branch_id AND l.status <> 'REOPENED'
			                  AND l.day > c.day) AS reopenable
			FROM branch_day_closings c JOIN branches b ON b.id = c.branch_id JOIN users su ON su.id = c.submitted_by
			LEFT JOIN users du ON du.id = c.decided_by LEFT JOIN users ru ON ru.id = c.reopened_by
			LEFT JOIN cash_movements m ON m.id = c.movement_id
			""";

	private final JdbcTemplate jdbc;
	private final CashBook book;
	private final BranchCashService branches;
	private final BranchAccess access;
	private final LedgerService ledger;
	private final AuditService audit;
	private final MoneyProperties money;
	private final Clock clock;

	public DayClosingService(JdbcTemplate jdbc, CashBook book, BranchCashService branches, BranchAccess access,
			LedgerService ledger, AuditService audit, MoneyProperties money, Clock clock) {
		this.jdbc = jdbc;
		this.book = book;
		this.branches = branches;
		this.access = access;
		this.ledger = ledger;
		this.audit = audit;
		this.money = money;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Page<Closing> list(AuthenticatedUser viewer, boolean waiting, UUID branchId, Pageable pageable) {
		Set<UUID> limit = access.limitOf(viewer, branchId);
		List<Object> args = new ArrayList<>();
		String where = waiting ? " WHERE c.status = 'SUBMITTED'" : " WHERE TRUE";
		if (limit != null) {
			where += " AND c.branch_id = ANY (?)";
			args.add(limit.toArray(UUID[]::new));
		}
		Long total = jdbc.queryForObject("SELECT count(*) FROM branch_day_closings c" + where, Long.class, args.toArray());
		args.add(pageable.getPageSize());
		args.add(pageable.getOffset());
		return new PageImpl<>(jdbc.query(CLOSINGS + where + " ORDER BY "
				+ (waiting ? "c.submitted_at, c.id" : "c.day DESC, c.submitted_at DESC, c.id") + " LIMIT ? OFFSET ?",
				(rs, i) -> closing(rs, viewer), args.toArray()), pageable, total == null ? 0 : total);
	}

	@Transactional
	public Closing close(AuthenticatedUser actor, UUID branchId, ClosingRequest r) {
		Set<UUID> limit = access.limitOf(actor);
		if ((limit != null && !limit.contains(branchId)) || jdbc.queryForList("SELECT id FROM branches WHERE id = ?", branchId).isEmpty()) {
			throw new ResourceNotFoundException("Branch", branchId);
		}
		if (!branches.handles(actor, branchId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "Only the branch's own employees close its day");
		}
		book.lock(branchId);
		Money counted = money(r.coins());
		for (int i = 0; i < BranchCash.NOTES.length; i++) {
			counted = counted.plus(money(BigDecimal.valueOf((long) BranchCash.NOTES[i] * r.notes().get(i))));
		}
		List<UUID> earlier = jdbc.queryForList("""
				SELECT id FROM branch_day_closings WHERE branch_id = ? AND day = ? AND status <> 'REOPENED' AND submitted_by = ?
				AND counted = ?""", UUID.class, branchId, r.day(), actor.userId(), counted.amount());
		if (!earlier.isEmpty()) {
			return load(earlier.getFirst(), actor);
		}
		LocalDate day = book.closable(branchId);
		if (!r.day().equals(day)) {
			throw new BusinessException(ErrorCode.CONFLICT, day == null ? "Today is already closed"
					: "The day to close is " + CashBook.DAY.format(day) + ": reload the page");
		}
		Money expected = book.onHand(branchId);
		if (!expected.equals(money(r.expected()))) {
			throw new BusinessException(ErrorCode.CONFLICT, "Cash moved while you were counting: the book now says "
					+ expected.display() + ". Reload the page and count again");
		}
		Money carried = book.unsettled(branchId);
		Money difference = counted.minus(expected).minus(carried);
		String explanation = r.explanation() == null || r.explanation().isBlank() ? null : r.explanation().strip();
		if (!difference.isZero() && explanation == null) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The cash is " + abs(difference).display()
					+ (difference.isNegative() ? " short" : " over") + ": count again, or explain it");
		}
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO branch_day_closings (id, branch_id, day, book_seq, opening, cash_in, cash_out, expected, carried, notes,
				                                 coins, counted, currency, explanation, status, submitted_by, submitted_at)
				SELECT ?, ?, ?, coalesce((SELECT max(seq) FROM branch_cash_entries WHERE branch_id = ?), 0), ? - t.cash_in + t.cash_out,
				       t.cash_in, t.cash_out, ?, ?, ?, ?, ?, ?, ?, 'SUBMITTED', ?, ?
				FROM (SELECT coalesce(sum(amount) FILTER (WHERE cash_in), 0) AS cash_in,
				             coalesce(sum(amount) FILTER (WHERE NOT cash_in), 0) AS cash_out
				      FROM branch_cash_entries WHERE branch_id = ? AND day = ?) t""", id, branchId, day, branchId, expected.amount(),
				expected.amount(), carried.amount(), r.notes().toArray(Integer[]::new), r.coins(), counted.amount(),
				counted.currency().getCurrencyCode(), explanation, actor.userId(), now(), branchId, day);
		audited(actor, AuditAction.BRANCH_DAY_CLOSED, id, Map.of("day", day.toString(), "expected", expected.toString(), "counted",
				counted.toString(), "difference", difference.toString()));
		return load(id, actor);
	}

	@Transactional
	public Closing accept(AuthenticatedUser actor, UUID closingId, String note) {
		Closing c = locked(closingId, actor, ClosingAction.ACCEPT);
		jdbc.update("""
				UPDATE branch_day_closings SET status = 'ACCEPTED', decided_by = ?, decided_at = ?, decision_note = ? WHERE id = ?""",
				actor.userId(), now(), note == null || note.isBlank() ? null : note.strip(), c.id());
		audited(actor, AuditAction.BRANCH_DAY_ACCEPTED, c.id(), Map.of("day", c.day().toString()));
		return load(c.id(), actor);
	}

	/** The correction is asked for by whoever counted and approved by the actor, so it shows among the cash movements too. */
	@Transactional
	public Closing settle(AuthenticatedUser actor, UUID closingId, String note) {
		require(note, "Say what was found");
		Closing c = locked(closingId, actor, ClosingAction.SETTLE);
		Money difference = Money.of(c.difference().amount(), c.difference().currency());
		boolean in = !difference.isNegative();
		Money amount = abs(difference);
		UUID movement = UUID.randomUUID();
		Timestamp now = now();
		String reason = (in ? "Cash over" : "Cash missing") + " at the closing of " + CashBook.DAY.format(c.day());
		String reference = jdbc.queryForObject("""
				INSERT INTO cash_movements (id, kind, status, from_branch_id, to_branch_id, amount, currency, reason, idempotency_key,
				                            requested_by, requested_at, decided_by, decided_at, decision_note, closed_at)
				SELECT ?, 'ADJUSTMENT', 'COMPLETED', ?, ?, ?, ?, ?, ?, submitted_by, submitted_at, ?, ?, ?, ?
				FROM branch_day_closings WHERE id = ? RETURNING reference""", String.class, movement, in ? null : c.branchId(),
				in ? c.branchId() : null, amount.amount(), amount.currency().getCurrencyCode(), reason, "closing-" + c.id(),
				actor.userId(), now, note.strip(), now, c.id());
		book.settle(c.branchId(), in, amount, reference, reason, movement, actor.userId());
		ledger.post(TransactionType.BRANCH_CASH_ADJUSTMENT, movement.toString(), "Correction " + reference, actor.userId(), in
				? List.of(Posting.debit(AccountType.BRANCH_CASH, null, amount), Posting.credit(AccountType.CASH_DIFFERENCES, null, amount))
				: List.of(Posting.debit(AccountType.CASH_DIFFERENCES, null, amount), Posting.credit(AccountType.BRANCH_CASH, null, amount)));
		jdbc.update("""
				UPDATE branch_day_closings SET status = 'SETTLED', decided_by = ?, decided_at = ?, decision_note = ?, movement_id = ?
				WHERE id = ?""", actor.userId(), now, note.strip(), movement, c.id());
		audited(actor, AuditAction.BRANCH_DAY_SETTLED, c.id(), Map.of("day", c.day().toString(), "difference", difference.toString(),
				"correction", reference));
		return load(c.id(), actor);
	}

	@Transactional
	public Closing reopen(AuthenticatedUser actor, UUID closingId, String reason) {
		require(reason, "Give a reason");
		Closing c = locked(closingId, actor, ClosingAction.REOPEN);
		jdbc.update("""
				UPDATE branch_day_closings SET status = 'REOPENED', reopened_by = ?, reopened_at = ?, reopen_reason = ? WHERE id = ?""",
				actor.userId(), now(), reason.strip(), c.id());
		audited(actor, AuditAction.BRANCH_DAY_REOPENED, c.id(), Map.of("day", c.day().toString(), "reason", reason.strip()));
		return load(c.id(), actor);
	}

	// ------------------------------------------------------------------------------------------ internal

	/** The closing, read once nobody else can touch the branch's cash, if the actor may do this to it. */
	private Closing locked(UUID id, AuthenticatedUser actor, ClosingAction action) {
		book.lock(load(id, actor).branchId());
		Closing c = load(id, actor);
		if (c.can().contains(action)) {
			return c;
		}
		if (actor.userId().equals(jdbc.queryForObject("SELECT submitted_by FROM branch_day_closings WHERE id = ?", UUID.class, id))) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "Someone else must check a closing you made");
		}
		throw new BusinessException(ErrorCode.CONFLICT, switch (action) {
			case ACCEPT -> c.status() == ClosingStatus.SUBMITTED ? "The cash does not agree: settle the difference"
					: "This closing is already decided";
			case SETTLE -> c.status() == ClosingStatus.SUBMITTED ? "The cash agrees: accept it" : "This closing is already decided";
			case REOPEN -> "Only the latest closing can be reopened, before any more cash moves";
		});
	}

	private Closing load(UUID id, AuthenticatedUser viewer) {
		Set<UUID> limit = access.limitOf(viewer);
		return jdbc.query(CLOSINGS + " WHERE c.id = ?", (rs, i) -> closing(rs, viewer), id).stream()
			.filter(c -> limit == null || limit.contains(c.branchId())).findFirst()
			.orElseThrow(() -> new ResourceNotFoundException("Closing", id));
	}

	private Closing closing(ResultSet rs, AuthenticatedUser viewer) throws SQLException {
		ClosingStatus status = ClosingStatus.valueOf(rs.getString("status"));
		boolean agrees = rs.getBigDecimal("difference").signum() == 0;
		boolean approves = viewer.hasPermission(PermissionCode.BRANCH_CASH_APPROVE.name());
		Set<ClosingAction> can = EnumSet.noneOf(ClosingAction.class);
		if (!viewer.userId().equals(rs.getObject("submitted_by", UUID.class))) {
			if (status == ClosingStatus.SUBMITTED && agrees
					&& (approves || viewer.hasPermission(PermissionCode.BRANCH_DAY_REVIEW.name()))) {
				can.add(ClosingAction.ACCEPT);
			}
			if (status == ClosingStatus.SUBMITTED && !agrees && approves) {
				can.add(ClosingAction.SETTLE);
			}
			if ((status == ClosingStatus.SUBMITTED || status == ClosingStatus.ACCEPTED) && approves && rs.getBoolean("reopenable")) {
				can.add(ClosingAction.REOPEN);
			}
		}
		return new Closing(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
				rs.getObject("day", LocalDate.class), status, response(rs, "opening"), response(rs, "cash_in"),
				response(rs, "cash_out"), response(rs, "expected"), response(rs, "carried"),
				List.of((Integer[]) rs.getArray("notes").getArray()), response(rs, "coins"), response(rs, "counted"),
				response(rs, "difference"), step(rs, "submitted", "explanation"), step(rs, "decided", "decision_note"),
				rs.getString("movement_reference"), step(rs, "reopened", "reopen_reason"), can);
	}

	private static Step step(ResultSet rs, String step, String note) throws SQLException {
		Timestamp at = rs.getTimestamp(step + "_at");
		return at == null ? null : new Step(rs.getString(step + "_name"), at.toInstant(), rs.getString(note));
	}

	private MoneyResponse response(ResultSet rs, String column) throws SQLException {
		return MoneyResponse.from(money(rs.getBigDecimal(column)));
	}

	private void audited(AuthenticatedUser actor, AuditAction action, UUID id, Map<String, Object> values) {
		audit.record(AuditRecord.of(actor.userId(), action, ENTITY, id).withNewValue(values));
	}

	private Money money(BigDecimal amount) {
		return Money.of(amount, money.defaultCurrency());
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

	private static Money abs(Money amount) {
		return amount.isNegative() ? amount.negate() : amount;
	}

	private static void require(String text, String message) {
		if (text == null || text.isBlank()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, message);
		}
	}

}
