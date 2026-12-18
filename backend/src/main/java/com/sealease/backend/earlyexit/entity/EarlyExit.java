package com.sealease.backend.earlyexit.entity;

import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import com.sealease.backend.common.money.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/** An investor's request to leave one investment before its term ends; see {@link EarlyExitStatus}. */
@Entity
@Table(name = "early_exits")
public class EarlyExit {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.TIME)
	private UUID id;

	@Column(name = "holding_id", nullable = false, updatable = false)
	private UUID holdingId;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "ticket_id", nullable = false, updatable = false)
	private UUID ticketId;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private EarlyExitStatus status;

	@Column(name = "reason", nullable = false, length = 1000, updatable = false)
	private String reason;

	@Column(name = "requested_at", nullable = false, updatable = false)
	private Instant requestedAt;

	@Column(name = "offer_amount", precision = 19, scale = 4)
	private BigDecimal offerAmount;

	@Column(name = "currency", length = 3)
	private String currency;

	@Column(name = "offer_note", length = 1000)
	private String offerNote;

	@Column(name = "offered_by")
	private UUID offeredBy;

	@Column(name = "offered_at")
	private Instant offeredAt;

	@Column(name = "decided_by")
	private UUID decidedBy;

	@Column(name = "decided_at")
	private Instant decidedAt;

	@Column(name = "decision_note", length = 1000)
	private String decisionNote;

	@Column(name = "withdrawal_id")
	private UUID withdrawalId;

	protected EarlyExit() {
	}

	public EarlyExit(UUID holdingId, UUID userId, UUID ticketId, String reason, Instant now) {
		this.holdingId = holdingId;
		this.userId = userId;
		this.ticketId = ticketId;
		this.reason = reason;
		this.requestedAt = now;
		this.status = EarlyExitStatus.REQUESTED;
	}

	/** Finance sets the settlement amount; it may set it again while the investor has not decided. */
	public void offer(UUID actorId, Money amount, String note, Instant now) {
		requireOpen();
		if (!amount.isPositive()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The settlement amount must be more than zero");
		}
		this.offerAmount = amount.amount();
		this.currency = amount.currency().getCurrencyCode();
		this.offerNote = note;
		this.offeredBy = actorId;
		this.offeredAt = now;
		this.status = EarlyExitStatus.OFFERED;
	}

	/** The investor accepted the settlement; {@code withdrawalId} pays it. */
	public void accept(UUID withdrawalId, Instant now) {
		if (status != EarlyExitStatus.OFFERED) {
			throw new BusinessException(ErrorCode.CONFLICT, status == EarlyExitStatus.REQUESTED
					? "Finance has not offered a settlement yet" : "This early exit is already " + label());
		}
		this.withdrawalId = withdrawalId;
		close(EarlyExitStatus.ACCEPTED, userId, null, now);
	}

	/** The investor said no to the offer, or withdrew the request before one was made. */
	public void decline(String note, Instant now) {
		requireOpen();
		close(EarlyExitStatus.DECLINED, userId, note, now);
	}

	/** Staff turned the request down. */
	public void reject(UUID actorId, String reason, Instant now) {
		requireOpen();
		close(EarlyExitStatus.REJECTED, actorId, reason, now);
	}

	private void close(EarlyExitStatus to, UUID actorId, String note, Instant now) {
		this.status = to;
		this.decidedBy = actorId;
		this.decidedAt = now;
		this.decisionNote = note;
	}

	private void requireOpen() {
		if (!status.isOpen()) {
			throw new BusinessException(ErrorCode.CONFLICT, "This early exit is already " + label());
		}
	}

	private String label() {
		return status.name().toLowerCase(java.util.Locale.ROOT);
	}

	public Money offer() {
		return offerAmount == null ? null : Money.of(offerAmount, Currency.getInstance(currency));
	}

	public UUID getId() {
		return id;
	}

	public UUID getHoldingId() {
		return holdingId;
	}

	public UUID getUserId() {
		return userId;
	}

	public UUID getTicketId() {
		return ticketId;
	}

	public EarlyExitStatus getStatus() {
		return status;
	}

	public String getReason() {
		return reason;
	}

	public Instant getRequestedAt() {
		return requestedAt;
	}

	public String getOfferNote() {
		return offerNote;
	}

	public Instant getOfferedAt() {
		return offeredAt;
	}

	public Instant getDecidedAt() {
		return decidedAt;
	}

	public String getDecisionNote() {
		return decisionNote;
	}

	public UUID getWithdrawalId() {
		return withdrawalId;
	}

}
