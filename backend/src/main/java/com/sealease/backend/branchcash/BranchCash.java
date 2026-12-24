package com.sealease.backend.branchcash;

import com.sealease.backend.common.money.MoneyResponse;
import jakarta.validation.constraints.DecimalMin;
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
		ADJUSTMENT("Correction");

		private final String label;

		Kind(String label) {
			this.label = label;
		}

		public String label() {
			return label;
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

	/** A branch's cash now. {@code free} is {@code onHand} less what is approved to leave but has not left yet. */
	public record Position(UUID branchId, String branch, boolean headOffice, boolean active, MoneyResponse onHand,
			MoneyResponse reserved, MoneyResponse free, MoneyResponse arriving, MoneyResponse limit, boolean overLimit,
			long openMovements, boolean operates) {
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

	/** @param limit the most cash the branch may hold; null stops cash being sent there */
	public record LimitRequest(@DecimalMin("1") @Digits(integer = 13, fraction = 2) BigDecimal limit) {
	}

}
