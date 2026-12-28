package com.sealease.backend.investorcare;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.branch.service.BranchAccess;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.common.time.DisplayTimeZone;
import com.sealease.backend.investorcare.InvestorCare.FollowUp;
import com.sealease.backend.investorcare.InvestorCare.FollowUpRequest;
import com.sealease.backend.investorcare.InvestorCare.FollowUpView;
import com.sealease.backend.investorcare.InvestorCare.Investment;
import com.sealease.backend.investorcare.InvestorCare.Maturity;
import com.sealease.backend.investorcare.InvestorCare.Note;
import com.sealease.backend.investorcare.InvestorCare.Overview;
import com.sealease.backend.investorcare.InvestorCare.Payment;
import com.sealease.backend.investorcare.InvestorCare.Ticket;
import com.sealease.backend.investorcare.InvestorCare.Withdrawal;
import com.sealease.backend.security.AuthenticatedUser;
import com.sealease.backend.user.entity.UserCodes;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Looking after investors: how they stand, what was agreed with them, what to do next and whose leases are ending. Branch
 * employees see their own branches' investors only, and a follow-up goes with the investor when they change branch.
 */
@Service
public class InvestorCareService {

	private static final String INVESTOR = "trim(u.first_name || ' ' || u.last_name) AS investor, u.user_number, b.name AS branch";
	private static final String BRANCH = " LEFT JOIN investor_branches ib ON ib.user_id = u.id AND ib.to_at IS NULL"
			+ " LEFT JOIN branches b ON b.id = ib.branch_id";

	private static final RowMapper<FollowUp> FOLLOW_UP = (rs, n) -> new FollowUp(rs.getObject("id", UUID.class),
			rs.getObject("user_id", UUID.class), rs.getString("investor"), UserCodes.format(rs.getLong("user_number")), rs.getString("branch"),
			rs.getString("subject"), rs.getObject("due_on", LocalDate.class), rs.getBoolean("overdue"), rs.getString("created_by"),
			rs.getString("done_by"), instant(rs, "done_at"), rs.getString("outcome"));

	private final JdbcTemplate jdbc;
	private final BranchAccess access;
	private final AuditService audit;
	private final DisplayTimeZone display;
	private final Clock clock;

	public InvestorCareService(JdbcTemplate jdbc, BranchAccess access, AuditService audit, DisplayTimeZone display, Clock clock) {
		this.jdbc = jdbc;
		this.access = access;
		this.audit = audit;
		this.display = display;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Overview overview(AuthenticatedUser viewer, UUID investorId) {
		requireInvestor(viewer, investorId);
		return new Overview(
				jdbc.query("""
						SELECT h.*, p.title FROM holdings h JOIN investment_products p ON p.id = h.product_id
						WHERE h.user_id = ? ORDER BY h.confirmed_at DESC, h.id""",
						(rs, n) -> new Investment(rs.getObject("order_id", UUID.class), rs.getString("title"), money(rs),
								rs.getBigDecimal("monthly_rent_percent"), rs.getString("status"),
								rs.getObject("lease_starts_on", LocalDate.class), rs.getObject("lease_ends_on", LocalDate.class)),
						investorId),
				totals("SELECT sum(rent_amount + capital_amount) AS amount, currency FROM rent_credits WHERE user_id = ?", investorId),
				totals("SELECT sum(amount) AS amount, currency FROM referral_earnings WHERE beneficiary_user_id = ?", investorId),
				totals("SELECT sum(amount) AS amount, currency FROM withdrawals WHERE status = 'PAID' AND user_id = ?", investorId),
				jdbc.query("""
						SELECT p.*, o.order_number FROM payments p JOIN orders o ON o.id = p.order_id
						WHERE p.user_id = ? ORDER BY p.created_at DESC LIMIT 5""",
						(rs, n) -> new Payment(rs.getObject("order_id", UUID.class), rs.getString("order_number"), money(rs),
								rs.getString("method"), rs.getString("status"), instant(rs, "created_at")), investorId),
				jdbc.query("SELECT * FROM withdrawals WHERE user_id = ? ORDER BY created_at DESC LIMIT 5",
						(rs, n) -> new Withdrawal(rs.getObject("id", UUID.class), rs.getString("reference"), money(rs),
								rs.getString("status"), instant(rs, "created_at")), investorId),
				jdbc.query("SELECT * FROM support_tickets WHERE user_id = ? ORDER BY created_at DESC LIMIT 5",
						(rs, n) -> new Ticket(rs.getString("reference"), rs.getString("subject"), rs.getString("status"),
								instant(rs, "created_at")), investorId));
	}

	@Transactional(readOnly = true)
	public List<Note> notes(AuthenticatedUser viewer, UUID investorId) {
		requireInvestor(viewer, investorId);
		return jdbc.query("""
				SELECT n.*, trim(a.first_name || ' ' || a.last_name) AS author
				FROM investor_notes n JOIN users a ON a.id = n.author_id
				WHERE n.user_id = ? ORDER BY n.created_at DESC, n.id LIMIT 100""",
				(rs, n) -> new Note(rs.getObject("id", UUID.class), rs.getString("body"), rs.getString("author"),
						instant(rs, "created_at")), investorId);
	}

	/** Notes are never changed, only added to. */
	@Transactional
	public void addNote(AuthenticatedUser actor, UUID investorId, String body) {
		requireInvestor(actor, investorId);
		jdbc.update("INSERT INTO investor_notes (user_id, author_id, body, created_at) VALUES (?, ?, ?, ?)", investorId,
				actor.userId(), body.strip(), now());
		// What was written stays out of the audit log, which outlives the investor's personal data.
		audit.record(AuditRecord.of(actor.userId(), AuditAction.INVESTOR_NOTE_ADDED, "USER", investorId));
	}

	/** One investor's follow-ups: open ones first, by day. */
	@Transactional(readOnly = true)
	public List<FollowUp> followUps(AuthenticatedUser viewer, UUID investorId) {
		requireInvestor(viewer, investorId);
		return jdbc.query(followUpsWhere("f.user_id = ?") + " ORDER BY f.done_at DESC NULLS FIRST, f.due_on, f.id LIMIT 50",
				FOLLOW_UP, today(), investorId);
	}

	/** @param mine only those the viewer added */
	@Transactional(readOnly = true)
	public Page<FollowUp> followUps(AuthenticatedUser viewer, FollowUpView view, boolean mine, Pageable pageable) {
		List<Object> args = new ArrayList<>();
		String where = switch (view) {
			case DUE -> "f.done_at IS NULL AND f.due_on <= ?";
			case UPCOMING -> "f.done_at IS NULL AND f.due_on > ?";
			case DONE -> "f.done_at IS NOT NULL";
		};
		if (view != FollowUpView.DONE) {
			args.add(today());
		}
		if (mine) {
			where += " AND f.created_by = ?";
			args.add(viewer.userId());
		}
		where += atBranches(viewer, args);
		String order = view == FollowUpView.DONE ? " ORDER BY f.done_at DESC, f.id" : " ORDER BY f.due_on, f.id";
		long total = count("SELECT count(*) FROM investor_follow_ups f JOIN users u ON u.id = f.user_id" + BRANCH + " WHERE " + where,
				args);
		args.addFirst(today());
		return page(followUpsWhere(where) + order, FOLLOW_UP, args, pageable, total);
	}

	@Transactional
	public void addFollowUp(AuthenticatedUser actor, UUID investorId, FollowUpRequest request) {
		requireInvestor(actor, investorId);
		if (request.dueOn().isBefore(today())) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose today or a later day");
		}
		jdbc.update("INSERT INTO investor_follow_ups (user_id, subject, due_on, created_by, created_at) VALUES (?, ?, ?, ?, ?)",
				investorId, request.subject().strip(), request.dueOn(), actor.userId(), now());
		audit.record(AuditRecord.of(actor.userId(), AuditAction.INVESTOR_FOLLOW_UP_ADDED, "USER", investorId)
			.withNewValue(Map.of("dueOn", request.dueOn().toString())));
	}

	@Transactional
	public void complete(AuthenticatedUser actor, UUID followUpId, String outcome) {
		UUID investorId = jdbc.queryForList("SELECT user_id FROM investor_follow_ups WHERE id = ?", UUID.class, followUpId).stream()
			.findFirst().orElseThrow(() -> new ResourceNotFoundException("Follow-up", followUpId));
		requireInvestor(actor, investorId);
		int changed = jdbc.update("""
				UPDATE investor_follow_ups SET done_by = ?, done_at = ?, outcome = ? WHERE id = ? AND done_at IS NULL""",
				actor.userId(), now(), outcome.strip(), followUpId);
		if (changed == 0) {
			throw new BusinessException(ErrorCode.CONFLICT, "This follow-up is already done");
		}
		audit.record(AuditRecord.of(actor.userId(), AuditAction.INVESTOR_FOLLOW_UP_DONE, "USER", investorId));
	}

	/** Running leases that end within so many days, soonest first. */
	@Transactional(readOnly = true)
	public Page<Maturity> maturities(AuthenticatedUser viewer, int days, Pageable pageable) {
		List<Object> args = new ArrayList<>(List.of(today().plusDays(days)));
		String from = " FROM holdings h JOIN users u ON u.id = h.user_id JOIN investment_products p ON p.id = h.product_id"
				+ BRANCH + " WHERE h.status = 'ACTIVE' AND h.lease_ends_on <= ?" + atBranches(viewer, args);
		return page("SELECT h.id, h.order_id, h.user_id, h.amount, h.currency, h.lease_ends_on, p.title, " + INVESTOR + from
				+ " ORDER BY h.lease_ends_on, h.id",
				(rs, n) -> new Maturity(rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class),
						rs.getObject("user_id", UUID.class), rs.getString("investor"), UserCodes.format(rs.getLong("user_number")),
						rs.getString("branch"), rs.getString("title"), money(rs), rs.getObject("lease_ends_on", LocalDate.class)),
				args, pageable, count("SELECT count(*)" + from, args));
	}

	// ----------------------------------------------------------------------------- internal

	/** An employee's account, or another branch's investor, is not found. */
	private void requireInvestor(AuthenticatedUser viewer, UUID investorId) {
		access.requireInvestor(viewer, investorId);
		if (!Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id
				               JOIN permissions p ON p.id = rp.permission_id
				               WHERE ur.user_id = ? AND p.code = 'INVESTOR_PORTAL')""", Boolean.class, investorId))) {
			throw new ResourceNotFoundException("User", investorId);
		}
	}

	/** Limits a query that joins {@link #BRANCH} to the viewer's branches. */
	private String atBranches(AuthenticatedUser viewer, List<Object> args) {
		Set<UUID> limit = access.limitOf(viewer);
		if (limit == null) {
			return "";
		}
		args.add(limit.toArray(UUID[]::new));
		return " AND ib.branch_id = ANY (?)";
	}

	/** Its first argument is today. */
	private static String followUpsWhere(String where) {
		return "SELECT f.id, f.user_id, f.subject, f.due_on, f.done_at, f.outcome, f.done_at IS NULL AND f.due_on < ? AS overdue, "
				+ INVESTOR + ", trim(c.first_name || ' ' || c.last_name) AS created_by, trim(d.first_name || ' ' || d.last_name) AS done_by"
				+ " FROM investor_follow_ups f JOIN users u ON u.id = f.user_id JOIN users c ON c.id = f.created_by"
				+ " LEFT JOIN users d ON d.id = f.done_by" + BRANCH + " WHERE " + where;
	}

	private long count(String sql, List<Object> args) {
		Long total = jdbc.queryForObject(sql, Long.class, args.toArray());
		return total == null ? 0 : total;
	}

	private <T> Page<T> page(String sql, RowMapper<T> mapper, List<Object> args, Pageable pageable, long total) {
		List<Object> all = new ArrayList<>(args);
		all.add(pageable.getPageSize());
		all.add(pageable.getOffset());
		return new PageImpl<>(jdbc.query(sql + " LIMIT ? OFFSET ?", mapper, all.toArray()), pageable, total);
	}

	private List<MoneyResponse> totals(String sql, UUID investorId) {
		return jdbc.query(sql + " GROUP BY currency ORDER BY currency", (rs, n) -> money(rs), investorId);
	}

	private LocalDate today() {
		return LocalDate.now(clock.withZone(display.zone()));
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

	private static MoneyResponse money(ResultSet rs) throws SQLException {
		return MoneyResponse.from(Money.of(rs.getBigDecimal("amount"), Currency.getInstance(rs.getString("currency"))));
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp at = rs.getTimestamp(column);
		return at == null ? null : at.toInstant();
	}

}
