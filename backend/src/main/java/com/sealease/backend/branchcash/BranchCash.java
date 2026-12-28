package com.sealease.backend.branchcash;

import com.sealease.backend.common.money.MoneyResponse;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Physical cash at branches: what is sent and received by the pages that manage it. */
public final class BranchCash {

	private BranchCash() {
	}

	/** Stored by name: never rename. */
	public enum Kind {
		/** Head Office sends cash to a branch (or puts cash from the bank into its own office). */
		FUNDING("Cash from Head Office"),
		/** From one branch to another, or back to Head Office. */
		TRANSFER("Cash transfer"),
		/** A branch pays cash into a company bank account. */
		BANK_DEPOSIT("Deposit into the bank"),
		EXPENSE("Branch expense"),
		/** Opening cash, or cash found missing or over. */
		ADJUSTMENT("Correction"),
		/** An investor paid for an order; Head Office confirms it afterwards. */
		INVESTOR_IN("Received from an investor"),
		/** An approved withdrawal handed to the investor. */
		INVESTOR_OUT("Paid to an investor"),
		/** Cash taken for an order and handed back, as Head Office allowed. */
		INVESTOR_REFUND("Handed back to an investor");

		private final String label;

		Kind(String label) {
			this.label = label;
		}

		public String label() {
			return label;
		}

		/** Recorded at the cash desk, never asked for as a movement. */
		public boolean isInvestorCash() {
			return this == INVESTOR_IN || this == INVESTOR_OUT || this == INVESTOR_REFUND;
		}
	}

	/** Stored by name: never rename. MISMATCH: what was counted on arrival is not what was sent. */
	public enum Status {
		REQUESTED, APPROVED, IN_TRANSIT, MISMATCH, COMPLETED, RETURNED, REJECTED, CANCELLED;

		public boolean isClosed() {
			return this == COMPLETED || this == RETURNED || this == REJECTED || this == CANCELLED;
		}
	}

	/** Stored by name: never rename. */
	public enum Category {
		OFFICE, UTILITIES, MAINTENANCE, TRAVEL, ADMINISTRATION, OTHER
	}

	/** What someone may do next with a movement. PAY is SEND for an expense, CONFIRM is COUNT for a bank deposit. */
	public enum Action {
		APPROVE, REJECT, CANCEL, SEND, PAY, COUNT, CONFIRM, RESOLVE
	}

	/**
	 * A branch's cash now.
	 *
	 * @param reserved approved to leave the branch, and still there
	 * @param owed     approved payouts its investors have not collected, and cash to hand back to them
	 * @param free     {@code onHand} less both and less unsettled missing cash; negative when the branch is short
	 * @param closingDay     the day to close next; null once today is closed
	 * @param closingOverdue that day is before today, and no cash moves until it is closed
	 * @param unsettled      counted differences nobody settled yet, below zero when cash is missing
	 * @param serves   the viewer takes and pays investors' cash here
	 * @param closes   the viewer counts the cash and closes the day here
	 * @param stranded investors' cash orders and payouts that wait here though the branch no longer does them
	 */
	public record Position(UUID branchId, String branch, boolean headOffice, boolean active, MoneyResponse onHand,
			MoneyResponse reserved, MoneyResponse owed, MoneyResponse free, MoneyResponse arriving, MoneyResponse limit,
			boolean overLimit, boolean collections, boolean payouts, MoneyResponse investorDailyLimit, long openMovements,
			LocalDate closingDay, boolean closingOverdue, MoneyResponse unsettled,
			boolean operates, boolean serves, boolean closes, long stranded) {
	}

	/** One day of a branch's cash book. */
	public record Book(Position position, LocalDate day, LocalDate today, MoneyResponse opening, MoneyResponse cashIn,
			MoneyResponse cashOut, MoneyResponse closing, List<Total> totals, List<Line> lines) {
	}

	/** The day's cash in and out of one kind. */
	public record Total(Kind kind, boolean cashIn, MoneyResponse amount) {
	}

	public record Line(UUID id, Kind kind, boolean cashIn, MoneyResponse amount, MoneyResponse balance, String reference,
			String particulars, String by, Instant at) {
	}

	/** Who did a step, when, and what they wrote; null while it has not happened. */
	public record Step(String by, Instant at, String note) {
	}

	/**
	 * @param from    where the cash comes from; null when not decided yet, or cash found
	 * @param to      where it goes; null when spent, or cash missing
	 * @param sentReference the slip, cheque or bill number
	 * @param arrived what was booked in the end, once Head Office settled a difference
	 * @param can     what the viewer may do with it now
	 */
	public record Movement(UUID id, String reference, Kind kind, Status status, UUID fromBranchId, String from,
			UUID toBranchId, String to, MoneyResponse amount, Category category, String reason, Step requested, Step decided,
			Step sent, String sentReference, Step counted, MoneyResponse countedAmount, Step resolved, MoneyResponse arrived,
			Set<Action> can) {
	}

	/** A branch cash can be sent to: its name only, also for employees who do not see that branch. */
	public record Destination(UUID id, String name) {
	}

	/** @param label the bank and the last digits of the account */
	public record BankAccount(UUID id, String label) {
	}

	/**
	 * @param branchId      the branch whose cash it is: it receives funding, and gives everything else
	 * @param otherBranchId where a transfer goes
	 * @param bankAccountId where a deposit is paid in
	 * @param reference     a deposit's slip number
	 * @param cashIn        for a correction: whether cash is added
	 */
	public record MovementRequest(@NotNull Kind kind, @NotNull UUID branchId, UUID otherBranchId, UUID bankAccountId,
			@NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount, Category category,
			@NotBlank @Size(max = 500) String reason, @Size(max = 100) String reference, Boolean cashIn) {
	}

	public record NoteRequest(@Size(max = 500) String note) {
	}

	/** @param bankAccountId for funding taken out of the bank; null when it comes from Head Office's cash */
	public record SendRequest(UUID bankAccountId, @Size(max = 100) String reference) {
	}

	/** @param amount what was counted, or what reached the bank account */
	public record CountRequest(@NotNull @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal amount,
			@Size(max = 500) String note) {
	}

	/** @param returned the sender has it back; otherwise {@code arrived} is what the receiver keeps */
	public record ResolveRequest(boolean returned, @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal arrived,
			@NotBlank @Size(max = 500) String note) {
	}

	/**
	 * @param limit              the most cash the branch may hold; null stops cash being sent there
	 * @param investorDailyLimit the most cash taken from, or paid to, one investor in a day
	 * @param collections        the branch takes its investors' cash
	 * @param payouts            the branch pays its investors' cash withdrawals
	 */
	public record SettingsRequest(@DecimalMin("1") @Digits(integer = 13, fraction = 2) BigDecimal limit,
			@DecimalMin("1") @Digits(integer = 13, fraction = 2) BigDecimal investorDailyLimit, Boolean collections,
			Boolean payouts) {
	}

	/** Stored by name: never rename. What the investor showed at the desk. */
	public enum Identity {
		PAN, AADHAAR, PASSPORT, DRIVING_LICENCE, VOTER_ID
	}

	/**
	 * Something to do at the cash desk now.
	 *
	 * @param id        the payment (to take or hand back cash) or the withdrawal (to pay)
	 * @param reference what the investor quotes: the payment's or withdrawal's number
	 * @param document  the order, or the receipt the cash was taken on
	 * @param blocked   why it cannot be done yet; null when it can
	 */
	public record DeskItem(Kind kind, UUID id, String reference, String document, UUID investorId, String investorCode,
			String investor, MoneyResponse amount, Instant since, String blocked) {
	}

	/** Head Office sends a waiting cash order or payout to another branch. */
	public record MoveRequest(@NotNull UUID branchId, @NotBlank @Size(max = 500) String reason) {
	}

	/** Cash that changed hands with an investor. */
	public record DeskRecord(UUID id, String reference, Kind kind, String branch, UUID investorId, String investorCode,
			String investor, String document, MoneyResponse amount, Identity identity, String note, String by, Instant at) {
	}

	/** Stored by name: never rename. */
	public enum ClosingStatus {
		/** Waits for Head Office. */
		SUBMITTED,
		/** The cash agreed. */
		ACCEPTED,
		/** The difference was corrected in the book. */
		SETTLED,
		/** Head Office opened the day again; a new closing replaces it. */
		REOPENED
	}

	/** What someone may do next with a closing. */
	public enum ClosingAction {
		ACCEPT, SETTLE, REOPEN
	}

	/** The notes a branch counts, in the order they are stored. */
	static final int[] NOTES = { 500, 200, 100, 50, 20, 10 };

	/**
	 * @param expected    the balance the branch saw while counting; refused when the book has moved on since
	 * @param notes       how many notes of 500, 200, 100, 50, 20 and 10
	 * @param coins       coins, as an amount
	 * @param explanation needed when the cash does not agree
	 */
	public record ClosingRequest(@NotNull LocalDate day, @NotNull @Digits(integer = 13, fraction = 2) BigDecimal expected,
			@NotNull @Size(min = 6, max = 6) List<@NotNull @Min(0) @Max(1_000_000) Integer> notes,
			@NotNull @DecimalMin("0") @Digits(integer = 9, fraction = 2) BigDecimal coins, @Size(max = 500) String explanation) {
	}

	/**
	 * @param carried    earlier differences not settled at the time
	 * @param difference {@code counted} less {@code expected} and {@code carried}: below zero when cash is missing
	 * @param settledBy  the correction in the book
	 * @param can        what the viewer may do with it now
	 */
	public record Closing(UUID id, UUID branchId, String branch, LocalDate day, ClosingStatus status, MoneyResponse opening,
			MoneyResponse cashIn, MoneyResponse cashOut, MoneyResponse expected, MoneyResponse carried, List<Integer> notes,
			MoneyResponse coins, MoneyResponse counted, MoneyResponse difference, Step submitted, Step decided, String settledBy,
			Step reopened, Set<ClosingAction> can) {
	}

	/** @param amount what was counted: exactly the amount due */
	public record TakeCashRequest(@NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount,
			@Size(max = 500) String note) {
	}

	/** @param identity what the investor showed */
	public record HandOverRequest(@NotNull Identity identity, @Size(max = 500) String note) {
	}

}
