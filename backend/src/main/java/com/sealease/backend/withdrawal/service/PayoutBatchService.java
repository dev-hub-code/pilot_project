package com.sealease.backend.withdrawal.service;

import com.sealease.backend.audit.AuditAction;
import com.sealease.backend.audit.AuditRecord;
import com.sealease.backend.audit.AuditService;
import com.sealease.backend.bankaccount.dto.PayoutAccount;
import com.sealease.backend.bankaccount.dto.PayoutInstruction;
import com.sealease.backend.bankaccount.service.BankAccountService;
import com.sealease.backend.branch.service.InvestorCashBranches;
import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.exception.ResourceNotFoundException;
import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.helpdesk.entity.RelatedType;
import com.sealease.backend.helpdesk.entity.TicketCategory;
import com.sealease.backend.helpdesk.entity.TicketPriority;
import com.sealease.backend.helpdesk.service.SupportService;
import com.sealease.backend.kafka.KafkaTopics;
import com.sealease.backend.ledger.service.AccountType;
import com.sealease.backend.ledger.service.LedgerService;
import com.sealease.backend.ledger.service.Posting;
import com.sealease.backend.ledger.service.TransactionType;
import com.sealease.backend.outbox.DomainEvent;
import com.sealease.backend.outbox.OutboxPublisher;
import com.sealease.backend.user.dto.UserAccount;
import com.sealease.backend.user.service.UserAccountService;
import com.sealease.backend.user.service.UserProfileService;
import com.sealease.backend.withdrawal.dto.BatchDetail;
import com.sealease.backend.withdrawal.dto.BatchFileResponse;
import com.sealease.backend.withdrawal.dto.BatchResponse;
import com.sealease.backend.withdrawal.dto.BatchResults;
import com.sealease.backend.withdrawal.dto.WithdrawalResponse;
import com.sealease.backend.withdrawal.entity.BatchStatus;
import com.sealease.backend.withdrawal.entity.Withdrawal;
import com.sealease.backend.withdrawal.entity.WithdrawalBatch;
import com.sealease.backend.withdrawal.entity.WithdrawalKind;
import com.sealease.backend.withdrawal.entity.WithdrawalPayoutMethod;
import com.sealease.backend.withdrawal.entity.WithdrawalStatus;
import com.sealease.backend.withdrawal.repository.WithdrawalBatchRepository;
import com.sealease.backend.withdrawal.repository.WithdrawalRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Paying withdrawal runs: each run's bank withdrawals form one batch and its cash withdrawals another, each with an
 * Excel sheet made and kept (encrypted) with the bank one - one row per withdrawal with the bank account it is paid
 * into. Finance pays a sheet by hand and uploads it back with a Status per row, which completes or fails those
 * withdrawals together ({@link #recordResults}); items can also be settled one by one.
 *
 * <p>A failed payment is held: the withdrawal stays FAILED with its money in transit, and a support ticket is opened
 * for the investor and assigned to the finance user who recorded the failure. Finance resolves it by marking it
 * paid (paid by hand) or returned (the money goes back to the investor's balance), which resolves the ticket.
 *
 * <p>Lock order is <em>batch, then its withdrawals in id order</em>. A batch closes once no item is in flight.
 */
@Service
public class PayoutBatchService {

	private static final String ENTITY = "WITHDRAWAL_BATCH";
	private static final String DEFAULT_FAILURE = "The bank did not pay it";
	private static final Set<String> PAID_WORDS = Set.of("PAID", "SUCCESS", "SUCCESSFUL", "COMPLETED");
	private static final Set<String> FAILED_WORDS = Set.of("FAILED", "FAIL", "REJECTED", "RETURNED");
	private static final int MAX_REFERENCE = 100;
	private static final int MAX_REASON = 500;
	private static final int MAX_FILENAME = 200;
	private static final String CASH_NOT_COLLECTED = "The cash was not collected at the office";

	private final WithdrawalBatchRepository batches;
	private final WithdrawalRepository withdrawals;
	private final WithdrawalService withdrawalService;
	private final BankAccountService bankAccounts;
	private final LedgerService ledger;
	private final SupportService support;
	private final OutboxPublisher outbox;
	private final AuditService audit;
	private final BatchFileStore files;
	private final UserAccountService accounts;
	private final UserProfileService profiles;
	private final WithdrawalHistory history;
	private final InvestorCashBranches cashBranches;
	private final Clock clock;

	public PayoutBatchService(WithdrawalBatchRepository batches, WithdrawalRepository withdrawals,
			WithdrawalService withdrawalService, BankAccountService bankAccounts, LedgerService ledger,
			SupportService support, OutboxPublisher outbox, AuditService audit, BatchFileStore files,
			UserAccountService accounts, UserProfileService profiles, WithdrawalHistory history,
			InvestorCashBranches cashBranches, Clock clock) {
		this.cashBranches = cashBranches;
		this.history = history;
		this.accounts = accounts;
		this.profiles = profiles;
		this.batches = batches;
		this.withdrawals = withdrawals;
		this.withdrawalService = withdrawalService;
		this.bankAccounts = bankAccounts;
		this.ledger = ledger;
		this.support = support;
		this.outbox = outbox;
		this.audit = audit;
		this.files = files;
		this.clock = clock;
	}

	/**
	 * Makes the bank or cash batch of a rent or referral withdrawal run. A bank batch gets its Excel sheet
	 * ("WR-00002-Rent-Bank.xlsx") for finance to pay from; a cash batch, paid by hand at the office, has none. Either way
	 * each withdrawal is a finance task from the start, marked paid (collected) or failed on its own.
	 */
	WithdrawalBatch createForRun(WithdrawalKind kind, WithdrawalPayoutMethod method, List<Withdrawal> items, String run,
			UUID actorId) {
		// What the batch pays out: each withdrawal's amount less its charges and tax.
		Money total = items.stream().map(Withdrawal::net).reduce(Money::plus).orElseThrow();
		WithdrawalBatch batch = batches.saveAndFlush(WithdrawalBatch.forRun(reference(), total, items.size(), kind, method,
				actorId));
		Instant now = clock.instant();
		for (Withdrawal w : items) {
			WithdrawalStatus before = w.getStatus();
			w.addToBatch(batch.getId(), now);
			history.record(w, before, actorId, batch.getReference(), false, WithdrawalHistory.Notice.PAYMENT_INITIATED);
		}
		withdrawals.flush();
		boolean cash = method == WithdrawalPayoutMethod.OFFICE_CASH;
		if (!cash) {
			files.save(batch.getId(), BatchFileStore.PAYMENT, run + "-" + kind.label() + "-Bank.xlsx", paymentFile(items),
					null, null, null);
		}
		audit.record(AuditRecord.of(actorId, AuditAction.WITHDRAWAL_BATCH_CREATED, ENTITY, batch.getId())
			.withNewValue(new LinkedHashMap<>(Map.of("reference", batch.getReference(), "run", run, "kind", kind,
					"payoutMethod", method, "items", items.size(), "total", batch.total().toString()))));
		publishBatch(KafkaTopics.WITHDRAWAL_BATCHED, "WithdrawalBatchCreated", batch);
		// Each withdrawal is now a finance task, to be marked paid (or failed) on its own.
		send(actorId, batch);
		return batch;
	}

	private String reference() {
		return "WB-" + String.format("%05d", batches.nextNumber());
	}

	/**
	 * The batch's Excel file with full account details: for a withdrawal run, its sheet in the current columns (see
	 * {@link #current}); for an older monthly batch, the file kept when it was made. Every download is audited. Refused before payment while
	 * any payee account is no longer verified.
	 */
	@Transactional
	public PayoutFile file(UUID actorId, UUID batchId) {
		WithdrawalBatch batch = load(batchId);
		List<Withdrawal> items = withdrawals.findByBatchIdOrderByCreatedAtAscIdAsc(batchId);
		if (batch.getStatus() == BatchStatus.CREATED && !batch.isOfficeCash()) {
			List<String> unverified = items.stream()
				.filter(w -> !bankAccounts.payoutAccount(w.getBankAccountId()).map(PayoutAccount::isVerified).orElse(false))
				.map(Withdrawal::getReference)
				.toList();
			if (!unverified.isEmpty()) {
				throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Bank accounts are no longer verified for "
						+ String.join(", ", unverified) + ": pay the others, and mark these failed when uploading the file");
			}
		}
		if (batch.isOfficeCash() && batch.getPeriod() == null) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"Cash at the office has no sheet: mark each withdrawal collected or not on the batch's page");
		}
		BatchFileStore.StoredFile file = files.payment(batchId)
			.orElseThrow(() -> new ResourceNotFoundException("Batch file", batchId));
		audit.record(AuditRecord.of(actorId, AuditAction.WITHDRAWAL_BATCH_EXPORTED, ENTITY, batchId)
			.withNewValue(Map.of("reference", batch.getReference(), "items", items.size(), "file", file.filename())));
		return new PayoutFile(file.filename(), current(batch, file, items));
	}

	/** One of the files kept with a batch (the payment file or an uploaded one). Audited. */
	@Transactional
	public PayoutFile storedFile(UUID actorId, UUID batchId, UUID fileId) {
		WithdrawalBatch batch = load(batchId);
		BatchFileStore.StoredFile file = files.content(batchId, fileId);
		audit.record(AuditRecord.of(actorId, AuditAction.WITHDRAWAL_BATCH_EXPORTED, ENTITY, batchId)
			.withNewValue(Map.of("reference", batch.getReference(), "file", file.filename())));
		return new PayoutFile(file.filename(), file.isPayment()
				? current(batch, file, withdrawals.findByBatchIdOrderByCreatedAtAscIdAsc(batchId)) : file.content());
	}

	/**
	 * A withdrawal run's sheet in the current columns (readable User ID, Withdrawal ID): built from its withdrawals,
	 * so a run made before a column was added gets it too. Batches of the monthly runs before withdrawal runs keep the
	 * file they were made with.
	 */
	private byte[] current(WithdrawalBatch batch, BatchFileStore.StoredFile file, List<Withdrawal> items) {
		// Monthly batches have a period; withdrawal runs' do not.
		if (batch.getPeriod() != null || !file.filename().toLowerCase(Locale.ROOT).endsWith(".xlsx") || items.isEmpty()) {
			return file.content();
		}
		return batch.isOfficeCash() ? file.content() : paymentFile(items);
	}

	@Transactional(readOnly = true)
	public List<BatchFileResponse> files(UUID batchId) {
		load(batchId);
		return files.list(batchId);
	}

	/**
	 * The bank sheet: one row per withdrawal with the account it is paid into, what it pays, and empty Status, UTR and
	 * Remarks. Two withdrawals of one investor are two transfers: a bank reference is evidence for one only.
	 */
	private byte[] paymentFile(List<Withdrawal> items) {
		Map<UUID, PayoutInstruction> payees = payees(items);
		Map<UUID, UserAccount> people = accounts.getAccounts(items.stream().map(Withdrawal::getUserId).distinct().toList());
		return WithdrawalSheet.write(items.stream().sorted(Comparator.comparing(Withdrawal::getReference)).map(w -> {
			PayoutInstruction payee = payees.get(w.getBankAccountId());
			return new WithdrawalSheet.Line(w.getReference(), userCode(people, w.getUserId()), payee.holderName(),
					payee.accountNumber(), payee.routingCode(), w.net().toMinorUnitScale());
		}).toList());
	}

	private Map<UUID, PayoutInstruction> payees(List<Withdrawal> items) {
		return bankAccounts.payoutInstructions(items.stream().map(Withdrawal::getBankAccountId).distinct().toList());
	}

	// ------------------------------------------------------------------------- results from the bank

	/** What {@link #recordResults} would do with this sheet, and every row to correct first. Changes nothing. */
	@Transactional(readOnly = true)
	public BatchResults previewResults(UUID actorId, UUID batchId, byte[] content) {
		WithdrawalBatch batch = load(batchId);
		return check(actorId, batch, withdrawals.findByBatchIdOrderByCreatedAtAscIdAsc(batchId), content).results();
	}

	/**
	 * Records the bank's results for a batch from its sheet uploaded back: each row's {@code Status} is PAID (with its
	 * {@code UTR}), FAILED (with why in {@code Remarks}) or blank (not known yet). Every row is checked first, under
	 * lock, and one bad row refuses the whole sheet. Uploading the same sheet again changes nothing. The sheet is kept
	 * with the batch.
	 */
	@Transactional
	public BatchResults recordResults(UUID actorId, UUID batchId, String filename, byte[] content) {
		WithdrawalBatch batch = lock(batchId);
		CheckedSheet sheet = check(actorId, batch, withdrawals.lockBatchItems(batchId), content);
		BatchResults results = sheet.results();
		if (!results.problems().isEmpty()) {
			BatchResults.Problem first = results.problems().getFirst();
			int more = results.problems().size() - 1;
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Nothing was recorded. Row " + first.row() + ": "
					+ first.message() + (more == 0 ? "" : " (and " + more + " more)"));
		}
		if (sheet.outcomes().isEmpty()) {
			return results;
		}
		Instant now = clock.instant();
		for (Outcome outcome : sheet.outcomes()) {
			if (outcome.paid()) {
				pay(actorId, batch, outcome.withdrawal(), outcome.detail(), AccountType.RENTAL_CASH);
			}
			else {
				fail(actorId, batch, outcome.withdrawal(), outcome.detail());
			}
			outcome.withdrawal().taskDone(now);
		}
		withdrawals.flush();
		closeIfDone(batch);
		String name = filename == null || filename.isBlank() ? batch.getReference() + "-results.xlsx" : filename.strip();
		if (!name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
			name += ".xlsx";
		}
		name = name.length() > MAX_FILENAME ? name.substring(name.length() - MAX_FILENAME) : name;
		files.save(batchId, BatchFileStore.RECONCILIATION, name, content, actorId, results.paid(), results.failed());
		audit.record(AuditRecord.of(actorId, AuditAction.WITHDRAWAL_BATCH_RECONCILED, ENTITY, batchId)
			.withNewValue(Map.of("reference", batch.getReference(), "file", name, "paid", results.paid(), "failed",
					results.failed(), "unchanged", results.unchanged())));
		return results;
	}

	/** One withdrawal a sheet settles: paid with its bank reference, or failed with the reason. */
	private record Outcome(Withdrawal withdrawal, boolean paid, String detail) {
	}

	private record CheckedSheet(List<Outcome> outcomes, BatchResults results) {
	}

	private CheckedSheet check(UUID actorId, WithdrawalBatch batch, List<Withdrawal> items, byte[] content) {
		if (batch.isOfficeCash()) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
					"Cash has no sheet: it is recorded where it is handed over");
		}
		// A closed batch takes the same sheet again, which changes nothing; a row that would change it is a problem.
		if (batch.getStatus() != BatchStatus.SENT && batch.getStatus() != BatchStatus.CLOSED) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "This batch is " + batch.getStatus());
		}
		// Spare rows, so that a row added or repeated by mistake is named rather than the sheet refused as a whole.
		List<WithdrawalSheet.Entry> entries = WithdrawalSheet.read(content, items.size() + 100);
		Map<String, Withdrawal> byReference = new HashMap<>();
		items.forEach(w -> byReference.put(w.getReference(), w));
		Map<UUID, PayoutInstruction> payees = payees(items);

		List<Outcome> outcomes = new ArrayList<>();
		List<BatchResults.Problem> problems = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		Map<String, String> references = new HashMap<>();
		int unchanged = 0;
		for (WithdrawalSheet.Entry entry : entries) {
			String reference = entry.get(WithdrawalSheet.WITHDRAWAL_ID).toUpperCase(Locale.ROOT);
			Withdrawal w = byReference.get(reference);
			String problem;
			if (w == null) {
				problem = reference.isEmpty() ? "There is no withdrawal ID" : "This withdrawal is not in " + batch.getReference();
			}
			else if (!seen.add(reference)) {
				problem = "This withdrawal is in the sheet more than once";
			}
			else {
				String status = entry.get(WithdrawalSheet.STATUS).toUpperCase(Locale.ROOT);
				boolean paid = PAID_WORDS.contains(status);
				String detail = entry.get(paid ? WithdrawalSheet.UTR : WithdrawalSheet.REMARKS);
				if (status.isEmpty() || recorded(w, status, detail)) {
					unchanged++;
					continue;
				}
				problem = paid || FAILED_WORDS.contains(status)
						? problem(actorId, w, payees.get(w.getBankAccountId()), entry, paid, detail)
						: "The status must be PAID, FAILED or blank";
				if (problem == null && paid) {
					String other = references.putIfAbsent(detail.toUpperCase(Locale.ROOT), reference);
					problem = other == null ? null : "This UTR is also given for " + other;
				}
				if (problem == null) {
					outcomes.add(new Outcome(w, paid, detail));
				}
			}
			if (problem != null) {
				problems.add(new BatchResults.Problem(entry.row(), w == null ? null : reference, problem));
			}
		}
		return new CheckedSheet(outcomes, results(batch, outcomes, unchanged, problems));
	}

	/** Whether a row only repeats the result already recorded for its withdrawal. */
	private static boolean recorded(Withdrawal w, String status, String detail) {
		return switch (w.getStatus()) {
			case PAID -> PAID_WORDS.contains(status) && detail.equalsIgnoreCase(w.getPayoutReference());
			case FAILED, RETURNED -> FAILED_WORDS.contains(status);
			default -> false;
		};
	}

	/** Why a row cannot be recorded: the rules of settling one withdrawal, and that the row is still the one sent out. */
	private String problem(UUID actorId, Withdrawal w, PayoutInstruction payee, WithdrawalSheet.Entry entry, boolean paid,
			String detail) {
		if (w.getStatus() != WithdrawalStatus.PROCESSING) {
			return "Already recorded as " + w.getStatus() + (w.getStatus() == WithdrawalStatus.PAID && paid
					? " with another UTR" : "");
		}
		if (w.getTaskAssigneeId() != null && !w.getTaskAssigneeId().equals(actorId)) {
			return "Another finance member is paying this withdrawal";
		}
		if (!sameAmount(entry.get(WithdrawalSheet.AMOUNT), w)) {
			return "The amount is not the " + w.net().display() + " this withdrawal pays";
		}
		if (payee == null || !withoutZeros(payee.accountNumber()).equals(withoutZeros(entry.get(WithdrawalSheet.ACCOUNT_NUMBER)))) {
			return "The account number is not the one this withdrawal is paid into";
		}
		if (!paid) {
			return detail.isEmpty() ? "Say in Remarks why it was not paid"
					: detail.length() > MAX_REASON ? "Remarks can have at most " + MAX_REASON + " characters" : null;
		}
		if (w.wasApprovedBy(actorId)) {
			return "You approved this withdrawal: someone else must pay it";
		}
		if (detail.isEmpty()) {
			return "Enter the bank's reference in UTR";
		}
		if (detail.length() > MAX_REFERENCE) {
			return "The UTR can have at most " + MAX_REFERENCE + " characters";
		}
		if (entry.mayBeRounded(WithdrawalSheet.UTR)) {
			return "Excel may have rounded this UTR: format the cell as Text and enter it again";
		}
		String usedBy = paidWithReference(w, detail);
		return usedBy == null ? null : "This UTR is already recorded for " + usedBy;
	}

	private static boolean sameAmount(String text, Withdrawal w) {
		try {
			return new BigDecimal(text.replace(",", "")).compareTo(w.net().toMinorUnitScale()) == 0;
		}
		catch (NumberFormatException e) {
			return false;
		}
	}

	/** Leading zeros aside, which are lost when a sheet is saved with its account numbers as numbers. */
	private static String withoutZeros(String accountNumber) {
		return accountNumber.replaceAll("\\s", "").replaceFirst("^0+", "").toUpperCase(Locale.ROOT);
	}

	private BatchResults results(WithdrawalBatch batch, List<Outcome> outcomes, int unchanged,
			List<BatchResults.Problem> problems) {
		Money paid = Money.zero(batch.total().currency());
		Money failed = paid;
		List<BatchResults.Row> rows = new ArrayList<>();
		for (Outcome outcome : outcomes) {
			Withdrawal w = outcome.withdrawal();
			paid = outcome.paid() ? paid.plus(w.net()) : paid;
			failed = outcome.paid() ? failed : failed.plus(w.net());
			rows.add(new BatchResults.Row(w.getId(), w.getReference(), w.getBankHolderName(), MoneyResponse.from(w.net()),
					outcome.paid(), outcome.detail()));
		}
		int paidCount = (int) outcomes.stream().filter(Outcome::paid).count();
		return new BatchResults(paidCount, MoneyResponse.from(paid), outcomes.size() - paidCount, MoneyResponse.from(failed),
				unchanged, rows, problems);
	}

	/** The user's readable ID ("SL03500") for the sheet. */
	private static String userCode(Map<UUID, UserAccount> people, UUID userId) {
		UserAccount person = people.get(userId);
		return person == null || person.userCode() == null ? userId.toString() : person.userCode();
	}

	private static String defaultFailure(WithdrawalBatch batch) {
		return batch.isOfficeCash() ? CASH_NOT_COLLECTED : DEFAULT_FAILURE;
	}

	private void send(UUID actorId, WithdrawalBatch batch) {
		Instant now = clock.instant();
		withdrawals.lockBatchItems(batch.getId()).stream()
			.filter(w -> w.getStatus() == WithdrawalStatus.BATCHED)
			.forEach(w -> {
				w.markProcessing(now);
				history.record(w, WithdrawalStatus.BATCHED, actorId, null, true, null);
			});
		batch.markSent(actorId, now);
		withdrawals.flush();
		audit.record(AuditRecord.of(actorId, AuditAction.WITHDRAWAL_BATCH_SENT, ENTITY, batch.getId())
			.withNewValue(Map.of("reference", batch.getReference())));
		publishBatch(KafkaTopics.WITHDRAWAL_PROCESSING, "WithdrawalBatchSent", batch);
	}

	/**
	 * One item: the bank paid it. A bank transfer needs the bank's reference (UTR) as evidence, used for no other paid
	 * withdrawal; a cash hand-over may give the receipt number. {@code mayAct} is checked on the locked withdrawal before
	 * anything changes (e.g. that the finance member holds its task).
	 */
	@Transactional
	public BatchDetail markPaid(UUID actorId, UUID batchId, UUID withdrawalId, String payoutReference,
			Consumer<Withdrawal> mayAct) {
		WithdrawalBatch batch = lockSent(batchId);
		Withdrawal withdrawal = item(batchId, withdrawalId);
		mayAct.accept(withdrawal);
		withdrawal.requirePayableBy(actorId);
		requireNotPaidByBranch(withdrawal);
		requireEvidence(withdrawal, payoutReference);
		pay(actorId, batch, withdrawal, blankToNull(payoutReference), AccountType.RENTAL_CASH);
		closeIfDone(batch);
		return detail(batchId);
	}

	/**
	 * A branch handed a withdrawal's cash to the investor, with its receipt number. The caller, holding the branch's
	 * cash, records it in the branch's book in the same transaction.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void paidByBranch(UUID actorId, UUID withdrawalId, String receiptNumber) {
		UUID batchId = withdrawals.findBatchIdById(withdrawalId)
			.orElseThrow(() -> new BusinessException(ErrorCode.CONFLICT, "This withdrawal is not approved for payment"));
		WithdrawalBatch batch = lockSent(batchId);
		Withdrawal withdrawal = item(batchId, withdrawalId);
		if (!withdrawal.isOfficeCash()) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "This withdrawal is not paid in cash");
		}
		withdrawal.requirePayableBy(actorId);
		pay(actorId, batch, withdrawal, receiptNumber, AccountType.BRANCH_CASH);
		withdrawal.taskDone(clock.instant());
		withdrawals.flush();
		closeIfDone(batch);
	}

	/** Cash is paid where it is: when a branch pays it, nobody else can mark it paid. */
	private void requireNotPaidByBranch(Withdrawal withdrawal) {
		if (withdrawal.getPayoutBranchId() != null) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, cashBranches.name(withdrawal.getPayoutBranchId())
					+ " pays this in cash and records it there");
		}
	}

	/** One item: the bank did not pay it. It is held, with a ticket, until finance resolves it. See {@link #markPaid}. */
	@Transactional
	public BatchDetail markFailed(UUID actorId, UUID batchId, UUID withdrawalId, String reason,
			Consumer<Withdrawal> mayAct) {
		WithdrawalBatch batch = lockSent(batchId);
		Withdrawal withdrawal = item(batchId, withdrawalId);
		mayAct.accept(withdrawal);
		fail(actorId, batch, withdrawal, reason.strip());
		closeIfDone(batch);
		return detail(batchId);
	}

	/**
	 * Settles a failed payment once its ticket is sorted out: {@code paid} when finance has paid it by hand (with the
	 * bank reference), otherwise the money is returned to the investor's balance for a later month. The ticket is
	 * resolved with a note to the investor.
	 */
	@Transactional
	public WithdrawalResponse resolveFailed(UUID actorId, UUID withdrawalId, boolean paid, String note) {
		Withdrawal withdrawal = withdrawals.findByIdForUpdate(withdrawalId)
			.orElseThrow(() -> new ResourceNotFoundException("Withdrawal", withdrawalId));
		if (withdrawal.getUserId().equals(actorId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN, "You cannot decide on your own withdrawal");
		}
		if (withdrawal.getStatus() != WithdrawalStatus.FAILED) {
			throw new BusinessException(ErrorCode.CONFLICT, "Only failed withdrawals are resolved; this one is "
					+ withdrawal.getStatus());
		}
		WithdrawalBatch batch = load(withdrawal.getBatchId());
		String text = blankToNull(note);
		String message;
		if (paid) {
			withdrawal.requirePayableBy(actorId);
			requireNotPaidByBranch(withdrawal);
			requireEvidence(withdrawal, text);
			pay(actorId, batch, withdrawal, text, AccountType.RENTAL_CASH);
			message = "Your withdrawal " + withdrawal.getReference() + " of " + withdrawal.amount().display()
					+ " has now been paid into your bank account" + (text == null ? "." : " (reference " + text + ").");
		}
		else {
			withdrawal.markReturned(clock.instant());
			withdrawals.flush();
			withdrawalService.release(withdrawal, actorId, "returned after a failed payment");
			history.record(withdrawal, WithdrawalStatus.FAILED, actorId, text, true, WithdrawalHistory.Notice.RETURNED);
			audit.record(AuditRecord.of(actorId, AuditAction.WITHDRAWAL_RETURNED, WithdrawalService.ENTITY, withdrawalId)
				.withNewValue(Map.of("amount", withdrawal.amount().toString(), "note", text == null ? "" : text)));
			withdrawalService.publish(KafkaTopics.WITHDRAWAL_FAILED, "WithdrawalReturned", withdrawal, Map.of());
			message = withdrawal.amount().display() + " from withdrawal " + withdrawal.getReference()
					+ " is back in your wallet, ready to withdraw again."
					+ (text == null ? "" : " " + text);
		}
		if (withdrawal.getTicketId() != null) {
			support.resolveWithNote(actorId, withdrawal.getTicketId(), message);
		}
		return WithdrawalResponse.forStaff(withdrawal);
	}

	// ------------------------------------------------------------------------------ queries

	@Transactional(readOnly = true)
	public Page<BatchResponse> search(BatchStatus status, Pageable pageable) {
		Page<WithdrawalBatch> page = status == null ? batches.findAll(pageable) : batches.findByStatus(status, pageable);
		return page.map(b -> summary(b, withdrawals.findByBatchIdOrderByCreatedAtAscIdAsc(b.getId())));
	}

	@Transactional(readOnly = true)
	public BatchDetail detail(UUID batchId) {
		WithdrawalBatch batch = load(batchId);
		List<Withdrawal> items = withdrawals.findByBatchIdOrderByCreatedAtAscIdAsc(batchId);
		List<UUID> userIds = items.stream().map(Withdrawal::getUserId).distinct().toList();
		Map<UUID, UserAccount> people = accounts.getAccounts(userIds);
		List<BatchDetail.Investor> investors = userIds.stream().map(userId -> {
			UserAccount person = people.get(userId);
			return new BatchDetail.Investor(userId, person == null ? null : person.userCode(),
					person == null ? null : (person.firstName() + " " + person.lastName()).strip(),
					batch.isOfficeCash() ? profiles.getProfile(userId).phone() : null);
		}).toList();
		return new BatchDetail(summary(batch, items), items.stream().map(WithdrawalResponse::forStaff).toList(), investors);
	}

	// ----------------------------------------------------------------------------- internal

	/**
	 * Completes a payment: the amount held in transit leaves the client-money account as what was paid, with the
	 * charges to the company's income and the tax withheld to what is owed to the tax authority. {@code source} is where
	 * the money was: the client-money account or branch cash. Posted once per
	 * withdrawal (the ledger refuses a second payout), so a repeated confirmation can never pay twice.
	 */
	private void pay(UUID actorId, WithdrawalBatch batch, Withdrawal withdrawal, String payoutReference,
			AccountType source) {
		String usedBy = paidWithReference(withdrawal, payoutReference);
		if (usedBy != null) {
			throw new BusinessException(ErrorCode.CONFLICT, "Reference " + payoutReference + " is already recorded for "
					+ usedBy + ": enter the reference of this payment");
		}
		Money amount = withdrawal.amount();
		WithdrawalStatus before = withdrawal.markPaid(payoutReference, clock.instant());
		withdrawals.flush();
		ledger.post(TransactionType.WITHDRAWAL_PAYOUT, withdrawal.getId().toString(),
				"Withdrawal " + withdrawal.getReference() + " paid (" + batch.getReference() + ")", actorId,
				List.of(Posting.debit(AccountType.WITHDRAWALS_IN_TRANSIT, null, amount),
						Posting.credit(source, null, withdrawal.net()),
						Posting.credit(AccountType.WITHDRAWAL_FEE_INCOME, null, withdrawal.fee()),
						Posting.credit(AccountType.TAX_WITHHELD, null, withdrawal.tax())));
		audit.record(AuditRecord.of(actorId, AuditAction.WITHDRAWAL_PAID, WithdrawalService.ENTITY, withdrawal.getId())
			.withNewValue(Map.of("batch", batch.getReference(), "amount", amount.toString(),
					"net", withdrawal.net().toString(), "fee", withdrawal.fee().toString(), "tax", withdrawal.tax().toString(),
					"payoutReference", payoutReference == null ? "" : payoutReference)));
		history.record(withdrawal, before, actorId, payoutReference, true, WithdrawalHistory.Notice.PAID);
		withdrawalService.publish(KafkaTopics.WITHDRAWAL_COMPLETED, "WithdrawalPaid", withdrawal, Map.of());
	}

	/**
	 * The paid withdrawal already recorded with {@code payoutReference} (bank reference or cash receipt), other than this
	 * one; null when there is none. One bank transfer pays one withdrawal, so a reference is evidence for one only.
	 */
	private String paidWithReference(Withdrawal withdrawal, String payoutReference) {
		if (payoutReference == null || payoutReference.isBlank()) {
			return null;
		}
		// A bank reference is one transfer to one withdrawal; a cash receipt may cover several payouts one investor
		// collects at the office, but never another investor's.
		return withdrawals.findPaidWithPayoutReference(withdrawal.getPayoutMethod(), payoutReference.strip(),
				withdrawal.getId(), withdrawal.isOfficeCash(), withdrawal.getUserId()).stream().findFirst().orElse(null);
	}

	/** A bank transfer is marked paid only with the bank's reference for it: the evidence it was paid. */
	private static void requireEvidence(Withdrawal withdrawal, String payoutReference) {
		if (!withdrawal.isOfficeCash() && (payoutReference == null || payoutReference.isBlank())) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED,
					"Enter the bank's payment reference (UTR) to mark a bank transfer paid");
		}
	}

	/**
	 * Settles one withdrawal from a payout provider's verified confirmation: paid with the provider's reference, or
	 * failed with its reason. Anything already settled is left alone, so a repeated confirmation changes nothing.
	 *
	 * @return whether the withdrawal changed
	 */
	@Transactional
	public boolean settleFromProvider(UUID withdrawalId, boolean paid, String providerReference, String reason) {
		// Locked before it is read: batch, then withdrawal, as everywhere else.
		UUID batchId = withdrawals.findBatchIdById(withdrawalId).orElse(null);
		if (batchId == null) {
			if (!withdrawals.existsById(withdrawalId)) {
				throw new ResourceNotFoundException("Withdrawal", withdrawalId);
			}
			return false;
		}
		WithdrawalBatch batch = lock(batchId);
		Withdrawal withdrawal = withdrawals.findByIdForUpdate(withdrawalId).orElseThrow();
		if (withdrawal.getStatus() != WithdrawalStatus.PROCESSING || batch.getStatus() != BatchStatus.SENT) {
			return false;
		}
		if (paid && withdrawal.getPayoutBranchId() != null) {
			return false; // Only the branch that hands the cash over knows it was paid.
		}
		if (paid && paidWithReference(withdrawal, providerReference) != null) {
			return false; // Evidence already used for another withdrawal: left for finance to reconcile.
		}
		// The member who initiated the payment owns any follow-up (a failed payment's ticket).
		UUID actor = withdrawal.getPaymentInitiatedBy() != null ? withdrawal.getPaymentInitiatedBy() : batch.getCreatedBy();
		if (paid) {
			pay(actor, batch, withdrawal, providerReference, AccountType.RENTAL_CASH);
		}
		else {
			fail(actor, batch, withdrawal, reason == null || reason.isBlank() ? defaultFailure(batch) : reason.strip());
		}
		closeIfDone(batch);
		return true;
	}

	/** Holds a payment the bank did not make and opens a ticket for it, assigned to the finance user recording it. */
	private void fail(UUID actorId, WithdrawalBatch batch, Withdrawal withdrawal, String reason) {
		withdrawal.markFailed(reason, clock.instant());
		withdrawals.flush();
		UUID ticketId = support.openOnBehalf(actorId, withdrawal.getUserId(), TicketCategory.WITHDRAWAL,
				RelatedType.WITHDRAWAL, withdrawal.getId(), withdrawal.getReference(),
				"Withdrawal " + withdrawal.getReference() + " could not be paid",
				"Your withdrawal " + withdrawal.getReference() + " of " + withdrawal.amount().display()
						+ (withdrawal.isOfficeCash() ? " in cash at our office"
								: " to " + (withdrawal.getBankName() == null ? "account" : withdrawal.getBankName()) + " •••• " + withdrawal.getBankAccountLast4())
						+ " could not be paid: " + reason + ". The amount is held safely while our finance team sorts it out;"
						+ " we will update you here.",
				TicketPriority.HIGH, actorId);
		withdrawal.linkTicket(ticketId);
		withdrawals.flush();
		audit.record(AuditRecord.of(actorId, AuditAction.WITHDRAWAL_FAILED, WithdrawalService.ENTITY, withdrawal.getId())
			.withNewValue(Map.of("batch", batch.getReference(), "reason", reason, "ticketId", ticketId.toString())));
		history.record(withdrawal, WithdrawalStatus.PROCESSING, actorId, reason, true, WithdrawalHistory.Notice.FAILED);
		withdrawalService.publish(KafkaTopics.WITHDRAWAL_FAILED, "WithdrawalFailed", withdrawal, Map.of("reason", reason));
	}

	private void closeIfDone(WithdrawalBatch batch) {
		boolean inFlight = withdrawals.findByBatchIdOrderByCreatedAtAscIdAsc(batch.getId()).stream()
			.anyMatch(w -> w.getStatus() == WithdrawalStatus.PROCESSING);
		if (!inFlight && batch.getStatus() == BatchStatus.SENT) {
			batch.close(clock.instant());
			batches.flush();
			audit.record(AuditRecord.of(null, AuditAction.WITHDRAWAL_BATCH_CLOSED, ENTITY, batch.getId())
				.withNewValue(Map.of("reference", batch.getReference())));
		}
	}

	private Withdrawal item(UUID batchId, UUID withdrawalId) {
		Withdrawal withdrawal = withdrawals.findByIdForUpdate(withdrawalId)
			.filter(w -> batchId.equals(w.getBatchId()))
			.orElseThrow(() -> new ResourceNotFoundException("Withdrawal in batch", withdrawalId));
		if (withdrawal.getStatus() != WithdrawalStatus.PROCESSING) {
			throw new BusinessException(ErrorCode.CONFLICT, "This withdrawal is already " + withdrawal.getStatus());
		}
		return withdrawal;
	}

	private WithdrawalBatch lockSent(UUID batchId) {
		WithdrawalBatch batch = lock(batchId);
		requireStatus(batch, BatchStatus.SENT, batch.getStatus() == BatchStatus.CREATED
				? "Mark the batch as being paid first" : "This batch is " + batch.getStatus());
		return batch;
	}

	private static void requireStatus(WithdrawalBatch batch, BatchStatus expected, String message) {
		if (batch.getStatus() != expected) {
			throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, message);
		}
	}

	private BatchResponse summary(WithdrawalBatch batch, List<Withdrawal> items) {
		long paid = items.stream().filter(w -> w.getStatus() == WithdrawalStatus.PAID).count();
		long failed = items.stream()
			.filter(w -> w.getStatus() == WithdrawalStatus.FAILED || w.getStatus() == WithdrawalStatus.RETURNED).count();
		long outstanding = items.stream()
			.filter(w -> w.getStatus() == WithdrawalStatus.BATCHED || w.getStatus() == WithdrawalStatus.PROCESSING).count();
		return BatchResponse.of(batch, paid, failed, outstanding);
	}

	private void publishBatch(String topic, String type, WithdrawalBatch batch) {
		outbox.publish(DomainEvent.of(topic, type, ENTITY, batch.getId(),
				Map.of("batchId", batch.getId().toString(), "reference", batch.getReference(),
						"currency", batch.getCurrency(), "items", batch.getItemCount(),
						"total", batch.total().amount().toPlainString())));
	}

	private WithdrawalBatch load(UUID batchId) {
		return batches.findById(batchId).orElseThrow(() -> new ResourceNotFoundException("Withdrawal batch", batchId));
	}

	private WithdrawalBatch lock(UUID batchId) {
		return batches.findByIdForUpdate(batchId)
			.orElseThrow(() -> new ResourceNotFoundException("Withdrawal batch", batchId));
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	/** A file kept with a batch: Excel, or CSV for batches from before Excel files. */
	public record PayoutFile(String filename, byte[] content) {

		public boolean excel() {
			return filename.toLowerCase(Locale.ROOT).endsWith(".xlsx");
		}

	}

}
