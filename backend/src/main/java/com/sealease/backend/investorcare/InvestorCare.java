package com.sealease.backend.investorcare;

import com.sealease.backend.common.money.MoneyResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What relationship managers send and receive. Nothing here carries bank details. */
public final class InvestorCare {

	private InvestorCare() {
	}

	/**
	 * @param returns     returns credited so far, per currency
	 * @param commissions referral commission earned so far, per currency
	 * @param withdrawn   paid out so far, per currency
	 * @param payments    the latest few, as are withdrawals and tickets
	 */
	public record Overview(List<Investment> investments, List<MoneyResponse> returns, List<MoneyResponse> commissions,
			List<MoneyResponse> withdrawn, List<Payment> payments, List<Withdrawal> withdrawals, List<Ticket> tickets) {
	}

	/** @param endsOn when the lease ends; null until the investor accepts the agreement */
	public record Investment(UUID orderId, String plan, MoneyResponse amount, BigDecimal monthlyPercent, String status,
			LocalDate startsOn, LocalDate endsOn) {
	}

	public record Payment(UUID orderId, String orderNumber, MoneyResponse amount, String method, String status, Instant at) {
	}

	public record Withdrawal(UUID id, String reference, MoneyResponse amount, String status, Instant at) {
	}

	/** The request and where it stands; the conversation stays with support. */
	public record Ticket(String reference, String subject, String status, Instant at) {
	}

	public record Note(UUID id, String body, String author, Instant at) {
	}

	public record NoteRequest(@NotBlank @Size(max = 2000) String body) {
	}

	/** @param branch null for an online investor at no branch */
	public record FollowUp(UUID id, UUID investorId, String investor, String userCode, String branch, String subject,
			LocalDate dueOn, boolean overdue, String createdBy, String doneBy, Instant doneAt, String outcome) {
	}

	public record FollowUpRequest(@NotBlank @Size(max = 200) String subject, @NotNull LocalDate dueOn) {
	}

	public record OutcomeRequest(@NotBlank @Size(max = 500) String outcome) {
	}

	/** Open ones due by today, open ones due later, or finished ones. */
	public enum FollowUpView {

		DUE, UPCOMING, DONE

	}

	public record Maturity(UUID holdingId, UUID orderId, UUID investorId, String investor, String userCode, String branch,
			String plan, MoneyResponse amount, LocalDate endsOn) {
	}

}
