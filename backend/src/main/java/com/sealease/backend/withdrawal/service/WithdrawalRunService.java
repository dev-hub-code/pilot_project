package com.sealease.backend.withdrawal.service;

import com.sealease.backend.branch.service.InvestorCashBranches;
import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.bankaccount.dto.PayoutAccount;
import com.sealease.backend.bankaccount.service.BankAccountService;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.money.MoneyProperties;
import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.demo.service.DemoAccountService;
import com.sealease.backend.kafka.KafkaTopics;
import com.sealease.backend.ledger.service.AccountType;
import com.sealease.backend.ledger.service.EarningsBalance;
import com.sealease.backend.ledger.service.LedgerService;
import com.sealease.backend.ledger.service.Posting;
import com.sealease.backend.ledger.service.TransactionType;
import com.sealease.backend.referral.dto.ReferralScheme;
import com.sealease.backend.referral.service.ReferralSchemeService;
import com.sealease.backend.user.dto.UserAccount;
import com.sealease.backend.user.entity.KycStatus;
import com.sealease.backend.user.entity.UserStatus;
import com.sealease.backend.user.service.UserAccountService;
import com.sealease.backend.user.service.UserProfileService;
import com.sealease.backend.withdrawal.dto.WithdrawalResponse;
import com.sealease.backend.withdrawal.dto.WithdrawalRunDetail;
import com.sealease.backend.withdrawal.dto.WithdrawalRunResponse.Skipped;
import com.sealease.backend.withdrawal.dto.WithdrawalRunResponse;
import com.sealease.backend.withdrawal.entity.Withdrawal;
import com.sealease.backend.withdrawal.entity.WithdrawalBatch;
import com.sealease.backend.withdrawal.entity.WithdrawalKind;
import com.sealease.backend.withdrawal.entity.WithdrawalPayoutMethod;
import com.sealease.backend.withdrawal.entity.WithdrawalStatus;
import com.sealease.backend.withdrawal.repository.WithdrawalRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Withdrawal runs, made by an admin whenever they choose, are for network investors only: online investors request their
 * own withdrawals ({@link WithdrawalRequestService}). A run withdraws every eligible network investor's rent or referral balances up to
 * that moment: each balance becomes one withdrawal, its amount moved from the balance into "withdrawals in transit" (in
 * progress). Balances of those who chose bank go on the run's bank sheet, and of those who chose cash on its cash sheet.
 *
 * <p>Nothing is paid until someone other than who made the run approves it ({@link #approve}): then each sheet becomes a
 * batch, the bank one with its Excel file, and every withdrawal a task for finance to pay. Whoever approved the run pays
 * none of it. Rejecting it ({@link #reject}) puts every amount back in the wallets.
 *
 * <p>An investor is left out of a sheet (and keeps the balances) when they cannot be paid that way, when a withdrawal
 * of one of its balances is still open or failed, or when their row would be below the minimum withdrawal. The whole
 * run is one transaction, and runs of one kind take turns (two clicks on "generate" make one run, not two). A run
 * that withdraws nothing is not recorded: the answer only says who was left out and why.
 */
@Service
public class WithdrawalRunService {

	private static final String ENTITY = "WITHDRAWAL_RUN";
	private static final TypeReference<List<Skipped>> SKIPPED = new TypeReference<>() {
	};
	private final JdbcTemplate jdbc;
	private final WithdrawalRepository withdrawals;
	private final WithdrawalService withdrawalService;
	private final PayoutBatchService batches;
	private final BankAccountService bankAccounts;
	private final UserAccountService accounts;
	private final UserProfileService profiles;
	private final LedgerService ledger;
	private final AuditService audit;
	private final ReferralPayoutModeService referralModes;
	private final WithdrawalSettingsService settings;
	private final MoneyProperties money;
	private final JsonMapper json;
	private final DemoAccountService demos;
	private final ReferralSchemeService schemes;
	private final WithdrawalHistory history;
	private final InvestorCashBranches cashBranches;
	private final Clock clock;

	public WithdrawalRunService(JdbcTemplate jdbc, WithdrawalRepository withdrawals, WithdrawalService withdrawalService,
			PayoutBatchService batches, BankAccountService bankAccounts, UserAccountService accounts,
			UserProfileService profiles, LedgerService ledger, AuditService audit, ReferralPayoutModeService referralModes,
			WithdrawalSettingsService settings, MoneyProperties money, JsonMapper json, DemoAccountService demos,
			ReferralSchemeService schemes, WithdrawalHistory history, InvestorCashBranches cashBranches, Clock clock) {
		this.cashBranches = cashBranches;
		this.history = history;
		this.jdbc = jdbc;
		this.withdrawals = withdrawals;
		this.withdrawalService = withdrawalService;
		this.batches = batches;
		this.bankAccounts = bankAccounts;
		this.accounts = accounts;
		this.profiles = profiles;
		this.ledger = ledger;
		this.audit = audit;
		this.referralModes = referralModes;
		this.settings = settings;
		this.money = money;
		this.json = json;
		this.demos = demos;
		this.schemes = schemes;
		this.clock = clock;
	}

	/**
	 * Withdraws every eligible network investor's rent balances (a RENT run) or referral balance (a REFERRAL run) into a
	 * bank sheet and a cash sheet. The other kind is left alone, for its own run. Online investors are not part of a run.
	 */
	@Transactional
	public WithdrawalRunResponse generate(UUID actorId, WithdrawalKind kind) {
		// Runs of one kind take turns, on every instance: the second waits, then finds the balances already withdrawn.
		jdbc.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> null, "withdrawal_run:" + kind.name());
		Currency currency = money.defaultCurrency();
		Money minimum = Money.of(settings.minimumAmount(), currency);
		UUID runId = UUID.randomUUID();
		Long number = jdbc.queryForObject("SELECT nextval('withdrawal_run_number_seq')", Long.class);
		String reference = "WR-" + String.format("%05d", number);
		Instant now = clock.instant();

		// Every network investor with something in any balance (at least a paisa), in a stable order.
		TreeSet<UUID> investors = new TreeSet<>();
		BigDecimal smallest = BigDecimal.ONE.movePointLeft(Math.max(currency.getDefaultFractionDigits(), 0));
		for (EarningsBalance balance : kind.balances()) {
			investors.addAll(ledger.investorsWithBalanceAtLeast(balance, currency, smallest));
		}
		investors.removeIf(userId -> schemes.schemeOf(userId) != ReferralScheme.NETWORK);

		Map<WithdrawalPayoutMethod, List<Withdrawal>> made = new EnumMap<>(WithdrawalPayoutMethod.class);
		List<Skipped> skipped = new ArrayList<>();
		for (UUID userId : investors) {
			for (Map.Entry<WithdrawalPayoutMethod, List<EarningsBalance>> sheet : sheets(userId, kind).entrySet()) {
				WithdrawalPayoutMethod method = sheet.getKey();
				Optional<PayoutAccount> account = method == WithdrawalPayoutMethod.BANK_TRANSFER
						? bankAccounts.verifiedPrimaryAccount(userId).flatMap(a -> bankAccounts.payoutAccount(a.id()))
						: Optional.empty();
				String reason = ineligible(userId, method, account, currency);
				if (reason != null) {
					if (hasMoney(userId, currency, sheet.getValue(), method)) {
						skipped.add(new Skipped(userId, method, reason));
					}
					continue;
				}
				// Serialises with everything else that spends these balances; amounts are read under the lock.
				Map<EarningsBalance, Money> amounts = new LinkedHashMap<>();
				for (EarningsBalance balance : sheet.getValue()) {
					if (!payable(ledger.investorBalance(userId, currency, balance), method).isPositive()) {
						continue;
					}
					Money available = payable(ledger.lockInvestorBalance(userId, currency, balance), method);
					if (!available.isPositive()) {
						continue;
					}
					if (withdrawals.existsByUserIdAndCurrencyAndBalanceAndStatusInAndEarlyExitIdIsNull(userId, currency.getCurrencyCode(),
							balance, List.of(WithdrawalStatus.FAILED))) {
						skipped.add(new Skipped(userId, method, "An earlier withdrawal failed and is being resolved"));
						continue;
					}
					if (withdrawals.existsByUserIdAndCurrencyAndBalanceAndStatusInAndEarlyExitIdIsNull(userId, currency.getCurrencyCode(),
							balance, WithdrawalStatus.OPEN)) {
						skipped.add(new Skipped(userId, method, "A withdrawal is already in progress"));
						continue;
					}
					amounts.put(balance, available);
				}
				Money total = amounts.values().stream().reduce(Money::plus).orElse(Money.zero(currency));
				// Small balances keep growing until the next run.
				if (total.isLessThan(minimum)) {
					continue;
				}
				amounts.forEach((balance, amount) -> made.computeIfAbsent(method, m -> new ArrayList<>())
					.add(withdraw(runId, reference, userId, method, balance, amount, account)));
			}
		}

		if (made.isEmpty()) {
			Money none = Money.zero(currency);
			return new WithdrawalRunResponse(null, null, kind, currency.getCurrencyCode(), now, actorId, null, null, 0,
					MoneyResponse.from(none), null, null, 0, MoneyResponse.from(none), withCodes(skipped), null, null, null, null,
					null, null);
		}
		int bankInvestors = investorsIn(made, WithdrawalPayoutMethod.BANK_TRANSFER);
		int cashInvestors = investorsIn(made, WithdrawalPayoutMethod.OFFICE_CASH);
		Money bankTotal = total(made, WithdrawalPayoutMethod.BANK_TRANSFER, currency);
		Money cashTotal = total(made, WithdrawalPayoutMethod.OFFICE_CASH, currency);
		jdbc.update("""
				INSERT INTO withdrawal_runs (id, reference, kind, currency, run_at, triggered_by, status, bank_count,
				                             bank_total, cash_count, cash_total, skipped)
				VALUES (?, ?, ?, ?, ?, ?, 'PENDING_APPROVAL', ?, ?, ?, ?, CAST(? AS jsonb))
				""", runId, reference, kind.name(), currency.getCurrencyCode(), Timestamp.from(now), actorId,
				bankInvestors, bankTotal.amount(),
				cashInvestors, cashTotal.amount(), json.writeValueAsString(skipped));
		audit.record(AuditRecord.of(actorId, AuditAction.SCHEDULED_WITHDRAWALS_RUN, ENTITY, runId)
			.withNewValue(Map.of("reference", reference, "kind", kind, "bankInvestors", bankInvestors, "bankTotal", bankTotal.toString(),
					"cashInvestors", cashInvestors, "cashTotal", cashTotal.toString(), "skipped", skipped.size())));
		return get(runId);
	}

	/**
	 * Someone other than who made the run approves it: its withdrawals become batches for finance to pay. Refused while
	 * any investor in it can no longer be paid this way (suspended, bank account removed): rejecting the run and making it
	 * again leaves them out.
	 */
	@Transactional
	public WithdrawalRunResponse approve(UUID approverId, UUID runId) {
		WithdrawalRunResponse run = lockPending(approverId, runId);
		List<Withdrawal> items = withdrawals.lockRunItems(runId);
		requireNoneOwn(approverId, items);
		List<String> problems = new ArrayList<>();
		for (Withdrawal w : items) {
			Optional<PayoutAccount> account = w.isOfficeCash() ? Optional.empty()
					: bankAccounts.payoutAccount(w.getBankAccountId()).filter(PayoutAccount::isVerified);
			String reason = ineligible(w.getUserId(), w.getPayoutMethod(), account, w.amount().currency());
			if (reason != null) {
				problems.add(accounts.getAccount(w.getUserId()).userCode() + " (" + reason + ")");
			}
		}
		if (!problems.isEmpty()) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Some investors can no longer be paid: "
					+ String.join(", ", problems.stream().distinct().toList())
					+ ". Reject the run and generate it again to leave them out");
		}
		Instant now = clock.instant();
		Map<WithdrawalPayoutMethod, List<Withdrawal>> sheets = new EnumMap<>(WithdrawalPayoutMethod.class);
		for (Withdrawal w : items) {
			WithdrawalStatus before = w.approve(approverId, now);
			history.record(w, before, approverId, null, true, null);
			withdrawalService.publish(KafkaTopics.WITHDRAWAL_APPROVED, "WithdrawalApproved", w,
					Map.of("scheduled", true, "run", run.reference()));
			sheets.computeIfAbsent(w.getPayoutMethod(), m -> new ArrayList<>()).add(w);
		}
		withdrawals.flush();
		WithdrawalBatch bank = batch(sheets, run.kind(), WithdrawalPayoutMethod.BANK_TRANSFER, run.reference(), approverId);
		WithdrawalBatch cash = batch(sheets, run.kind(), WithdrawalPayoutMethod.OFFICE_CASH, run.reference(), approverId);
		jdbc.update("""
				UPDATE withdrawal_runs SET status = 'APPROVED', decided_by = ?, decided_at = ?, bank_batch_id = ?, cash_batch_id = ?
				WHERE id = ?""", approverId, Timestamp.from(now), bank == null ? null : bank.getId(),
				cash == null ? null : cash.getId(), runId);
		audit.record(AuditRecord.of(approverId, AuditAction.WITHDRAWAL_RUN_APPROVED, ENTITY, runId)
			.withNewValue(Map.of("reference", run.reference(), "madeBy", run.triggeredBy(), "withdrawals", items.size(),
					"bankBatch", bank == null ? "" : bank.getReference(), "cashBatch", cash == null ? "" : cash.getReference())));
		return get(runId);
	}

	/** Turns the run down, with a reason investors see on their withdrawal: every amount goes back to its wallet. */
	@Transactional
	public WithdrawalRunResponse reject(UUID actorId, UUID runId, String reason) {
		WithdrawalRunResponse run = lockPending(actorId, runId);
		String why = reason.strip();
		List<Withdrawal> items = withdrawals.lockRunItems(runId);
		requireNoneOwn(actorId, items);
		Instant now = clock.instant();
		for (Withdrawal w : items) {
			WithdrawalStatus before = w.reject(actorId, why, now);
			withdrawals.flush();
			withdrawalService.release(w, actorId, "rejected with run " + run.reference());
			history.record(w, before, actorId, why, true, null);
		}
		jdbc.update("UPDATE withdrawal_runs SET status = 'REJECTED', decided_by = ?, decided_at = ?, decision_reason = ? WHERE id = ?",
				actorId, Timestamp.from(now), why, runId);
		audit.record(AuditRecord.of(actorId, AuditAction.WITHDRAWAL_RUN_REJECTED, ENTITY, runId)
			.withNewValue(Map.of("reference", run.reference(), "madeBy", run.triggeredBy(), "withdrawals", items.size(),
					"reason", why)));
		return get(runId);
	}

	/** The run, locked: two people deciding at once are served one after the other. */
	private WithdrawalRunResponse lockPending(UUID actorId, UUID runId) {
		jdbc.query("SELECT id FROM withdrawal_runs WHERE id = ? FOR UPDATE", rs -> null, runId);
		WithdrawalRunResponse run = get(runId);
		if (run.status() != WithdrawalRunResponse.Status.PENDING_APPROVAL) {
			throw new BusinessException(ErrorCode.CONFLICT, "This run has already been decided");
		}
		if (run.triggeredBy().equals(actorId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "You made this run: someone else must decide it");
		}
		return run;
	}

	private static void requireNoneOwn(UUID actorId, List<Withdrawal> items) {
		if (items.stream().anyMatch(w -> w.getUserId().equals(actorId))) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "This run pays you: someone else must decide it");
		}
	}

	/** One run with every withdrawal in it and who each pays, for whoever decides it. */
	@Transactional(readOnly = true)
	public WithdrawalRunDetail detail(UUID runId) {
		WithdrawalRunResponse run = get(runId);
		List<Withdrawal> items = withdrawals.findByRunIdOrderByReference(runId);
		Map<UUID, UserAccount> people = accounts.getAccounts(items.stream().map(Withdrawal::getUserId).distinct().toList());
		return new WithdrawalRunDetail(run, items.stream().map(w -> {
			UserAccount person = people.get(w.getUserId());
			return person == null ? WithdrawalResponse.forStaff(w)
					: WithdrawalResponse.forStaff(w).withInvestor(person.userCode(), name(person));
		}).toList());
	}

	private WithdrawalRunResponse get(UUID runId) {
		return read("WHERE r.id = ?", runId).stream().findFirst()
			.orElseThrow(() -> new ResourceNotFoundException("Payout run", runId));
	}

	@Transactional(readOnly = true)
	public List<WithdrawalRunResponse> recent(int limit) {
		return read("ORDER BY r.run_at DESC LIMIT ?", limit);
	}

	private List<WithdrawalRunResponse> read(String which, Object arg) {
		return jdbc.query("""
				SELECT r.*, b.reference AS bank_reference, c.reference AS cash_reference FROM withdrawal_runs r
				LEFT JOIN withdrawal_batches b ON b.id = r.bank_batch_id
				LEFT JOIN withdrawal_batches c ON c.id = r.cash_batch_id
				""" + which, run(), arg).stream().map(this::withNames).toList();
	}

	private WithdrawalRunResponse withNames(WithdrawalRunResponse r) {
		Map<UUID, UserAccount> staff = accounts.getAccounts(Stream.of(r.triggeredBy(), r.decidedBy()).filter(Objects::nonNull)
			.distinct().toList());
		return new WithdrawalRunResponse(r.id(), r.reference(), r.kind(), r.currency(), r.runAt(), r.triggeredBy(),
				r.bankBatchId(), r.bankBatchReference(), r.bankInvestors(), r.bankTotal(), r.cashBatchId(),
				r.cashBatchReference(), r.cashInvestors(), r.cashTotal(), withCodes(r.skipped()), r.status(),
				name(staff.get(r.triggeredBy())), r.decidedBy(), r.decidedBy() == null ? null : name(staff.get(r.decidedBy())),
				r.decidedAt(), r.decisionReason());
	}

	private static String name(UserAccount person) {
		return person == null ? null : (person.firstName() + " " + person.lastName()).strip();
	}

	/** The left-out investors with their readable IDs ("SL03500"). */
	private List<Skipped> withCodes(List<Skipped> skipped) {
		Map<UUID, UserAccount> people = accounts.getAccounts(skipped.stream().map(Skipped::userId).distinct().toList());
		return skipped.stream().map(k -> {
			UserAccount person = people.get(k.userId());
			return new Skipped(k.userId(), person == null ? null : person.userCode(), k.payoutMethod(), k.reason());
		}).toList();
	}

	// ----------------------------------------------------------------------------- internal

	/** The run's balances go on the sheet the investor chose to be paid by. */
	private Map<WithdrawalPayoutMethod, List<EarningsBalance>> sheets(UUID userId, WithdrawalKind kind) {
		return Map.of(referralModes.current(userId).mode(), kind.balances());
	}

	private boolean hasMoney(UUID userId, Currency currency, List<EarningsBalance> balances, WithdrawalPayoutMethod method) {
		return balances.stream().anyMatch(b -> payable(ledger.investorBalance(userId, currency, b), method).isPositive());
	}

	private Withdrawal withdraw(UUID runId, String run, UUID userId, WithdrawalPayoutMethod method, EarningsBalance balance,
			Money amount, Optional<PayoutAccount> account) {
		String key = "run:" + run + ":" + balance;
		String reference = "WD-" + withdrawals.nextNumber();
		Withdrawal withdrawal = withdrawals.saveAndFlush(method == WithdrawalPayoutMethod.BANK_TRANSFER
				? Withdrawal.scheduled(runId, reference, userId, amount, key, balance, account.orElseThrow().id(),
						account.get().holderName(), account.get().bankName(), account.get().last4())
				: Withdrawal.scheduledCash(runId, reference, userId, amount, key, balance).paidAt(cashBranch(userId)));
		ledger.post(TransactionType.WITHDRAWAL_RESERVE, withdrawal.getId().toString(),
				balanceLabel(balance) + " withdrawal " + withdrawal.getReference() + " in run " + run, null,
				List.of(Posting.debit(balance.account(), userId, amount),
						Posting.credit(AccountType.WITHDRAWALS_IN_TRANSIT, null, amount)));
		audit.record(AuditRecord.of(null, AuditAction.WITHDRAWAL_REQUESTED, WithdrawalService.ENTITY, withdrawal.getId())
			.withNewValue(Map.of("reference", withdrawal.getReference(), "amount", amount.toString(), "balance", balance,
					"payoutMethod", method, "run", run)));
		history.record(withdrawal, null, null, "Withdrawal run " + run, true, null);
		return withdrawal;
	}

	private WithdrawalBatch batch(Map<WithdrawalPayoutMethod, List<Withdrawal>> made, WithdrawalKind kind,
			WithdrawalPayoutMethod method, String run, UUID actorId) {
		List<Withdrawal> items = made.getOrDefault(method, List.of());
		return items.isEmpty() ? null : batches.createForRun(kind, method, items, run, actorId);
	}

	private static int investorsIn(Map<WithdrawalPayoutMethod, List<Withdrawal>> made, WithdrawalPayoutMethod method) {
		return (int) made.getOrDefault(method, List.of()).stream().map(Withdrawal::getUserId).distinct().count();
	}

	private static Money total(Map<WithdrawalPayoutMethod, List<Withdrawal>> made, WithdrawalPayoutMethod method,
			Currency currency) {
		return made.getOrDefault(method, List.of()).stream().map(Withdrawal::amount).reduce(Money::plus)
			.orElse(Money.zero(currency));
	}

	/** Why an investor cannot be paid this way, or null when they can. */
	String ineligible(UUID userId, WithdrawalPayoutMethod method, Optional<PayoutAccount> account,
			Currency currency) {
		if (accounts.getAccount(userId).status() != UserStatus.ACTIVE) {
			return "The account is not active";
		}
		if (demos.isDemo(userId)) {
			return "A demo account is not paid out";
		}
		if (profiles.kycStatusOf(userId) != KycStatus.APPROVED) {
			return "Identity verification is not approved";
		}
		if (method == WithdrawalPayoutMethod.BANK_TRANSFER) {
			if (account.isEmpty()) {
				return "No verified primary bank account";
			}
			if (!account.get().currency().equals(currency.getCurrencyCode())) {
				return "The primary bank account is in " + account.get().currency();
			}
		}
		return null;
	}

	/** Whole minor units only; any fraction stays in the balance for the next run. */
	static Money whole(Money amount) {
		int digits = Math.max(amount.currency().getDefaultFractionDigits(), 0);
		return Money.of(amount.amount().setScale(digits, RoundingMode.DOWN), amount.currency());
	}

	/** What can be paid this way: cash in whole rupees, as nobody hands over paise. The rest stays in the balance. */
	static Money payable(Money amount, WithdrawalPayoutMethod method) {
		return method == WithdrawalPayoutMethod.OFFICE_CASH
				? Money.of(amount.amount().setScale(0, RoundingMode.DOWN), amount.currency()) : whole(amount);
	}

	private static String balanceLabel(EarningsBalance balance) {
		return balance == EarningsBalance.REFERRAL ? "Referral" : "Returns";
	}

	private RowMapper<WithdrawalRunResponse> run() {
		return (rs, i) -> {
			Currency currency = Currency.getInstance(rs.getString("currency"));
			String kind = rs.getString("kind");
			return new WithdrawalRunResponse(rs.getObject("id", UUID.class), rs.getString("reference"),
					kind == null ? null : WithdrawalKind.valueOf(kind), currency.getCurrencyCode(), rs.getTimestamp("run_at").toInstant(), rs.getObject("triggered_by", UUID.class),
					rs.getObject("bank_batch_id", UUID.class), rs.getString("bank_reference"), rs.getInt("bank_count"),
					MoneyResponse.from(Money.of(rs.getBigDecimal("bank_total"), currency)),
					rs.getObject("cash_batch_id", UUID.class), rs.getString("cash_reference"), rs.getInt("cash_count"),
					MoneyResponse.from(Money.of(rs.getBigDecimal("cash_total"), currency)),
					json.readValue(rs.getString("skipped"), SKIPPED), WithdrawalRunResponse.Status.valueOf(rs.getString("status")),
					null, rs.getObject("decided_by", UUID.class), null,
					rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(),
					rs.getString("decision_reason"));
		};
	}

	/** Who hands over a new cash withdrawal; null when Head Office does, at the office. */
	private UUID cashBranch(UUID userId) {
		return cashBranches.paying(userId).map(InvestorCashBranches.CashBranch::id).orElse(null);
	}

}
