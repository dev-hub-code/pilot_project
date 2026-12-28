package com.sealease.backend.payment.entity;

import com.sealease.backend.common.money.Money;
import com.sealease.backend.common.persistence.BaseEntity;
import com.sealease.backend.payment.provider.PaymentProvider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/** One attempt to pay an order, through one provider. */
@Entity
@Table(name = "payments")
public class Payment extends BaseEntity {

	@Column(name = "order_id", nullable = false, updatable = false)
	private UUID orderId;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "method", nullable = false, updatable = false, length = 20)
	private PaymentMethod method;

	@Column(name = "provider", nullable = false, updatable = false, length = 20)
	private String provider;

	@Column(name = "provider_reference", nullable = false, updatable = false, length = 100)
	private String providerReference;

	@Column(name = "amount", nullable = false, updatable = false, precision = 19, scale = 4)
	private BigDecimal amount;

	@Column(name = "currency", nullable = false, updatable = false, length = 3)
	private String currency;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private PaymentStatus status;

	@Column(name = "idempotency_key", nullable = false, updatable = false, length = 100)
	private String idempotencyKey;

	@Column(name = "failure_reason", length = 500)
	private String failureReason;

	@Column(name = "external_reference", length = 100)
	private String externalReference;

	@Column(name = "confirmed_by")
	private UUID confirmedBy;

	@Column(name = "settled_at")
	private Instant settledAt;

	@Column(name = "refunded_by")
	private UUID refundedBy;

	@Column(name = "refunded_at")
	private Instant refundedAt;

	@Column(name = "refund_reference", length = 100)
	private String refundReference;

	@Column(name = "refund_reason", length = 500)
	private String refundReason;

	@Column(name = "company_bank_account_id")
	private UUID companyBankAccountId;

	@Enumerated(EnumType.STRING)
	@Column(name = "deposit_mode", length = 20)
	private DepositMode depositMode;

	@Column(name = "deposit_reference", length = 100)
	private String depositReference;

	@Column(name = "deposit_submitted_at")
	private Instant depositSubmittedAt;

	@Column(name = "receipt_number", length = 100)
	private String receiptNumber;

	@Column(name = "receipt_submitted_at")
	private Instant receiptSubmittedAt;

	/**
	 * The branch the investor brings the cash to, fixed when they choose cash; null for the office's own procedure. Changed
	 * only by {@code CashDeskService.move}.
	 */
	@Column(name = "collect_branch_id", updatable = false)
	private UUID collectBranchId;

	/** The branch that took this payment's cash, and who took it; null for any other payment. */
	@Column(name = "cash_branch_id")
	private UUID cashBranchId;

	@Column(name = "cash_received_by")
	private UUID cashReceivedBy;

	/** Head Office's leave for the branch to hand the cash back. */
	@Column(name = "refund_authorized_by")
	private UUID refundAuthorizedBy;

	@Column(name = "refund_authorized_at")
	private Instant refundAuthorizedAt;

	/** The finance member who took the task of confirming or rejecting this payment; only they may decide it. */
	@Column(name = "task_assignee_id")
	private UUID taskAssigneeId;

	@Column(name = "task_assigned_at")
	private Instant taskAssignedAt;

	/** Where to pay a virtual-account payment (set once, when it is opened). */
	@Column(name = "virtual_account_number", updatable = false, length = 40)
	private String virtualAccountNumber;

	@Column(name = "virtual_account_ifsc", updatable = false, length = 11)
	private String virtualAccountIfsc;

	@Column(name = "virtual_account_name", updatable = false, length = 120)
	private String virtualAccountName;

	@Column(name = "virtual_account_bank", updatable = false, length = 120)
	private String virtualAccountBank;

	@Column(name = "virtual_upi_id", updatable = false, length = 100)
	private String virtualUpiId;

	protected Payment() {
	}

	public Payment(UUID orderId, UUID userId, PaymentMethod method, String provider, String providerReference,
			Money amount, String idempotencyKey) {
		this.orderId = orderId;
		this.userId = userId;
		this.method = method;
		this.provider = provider;
		this.providerReference = providerReference;
		this.amount = amount.amount();
		this.currency = amount.currency().getCurrencyCode();
		this.status = PaymentStatus.PENDING;
		this.idempotencyKey = idempotencyKey;
	}

	/** Where the investor pays a virtual-account payment, as the provider opened it. */
	public void recordVirtualAccount(PaymentProvider.VirtualAccountDetails details) {
		if (method != PaymentMethod.VIRTUAL_ACCOUNT) {
			throw new IllegalStateException("Only virtual-account payments have a virtual account");
		}
		this.virtualAccountNumber = details.accountNumber();
		this.virtualAccountIfsc = details.ifsc();
		this.virtualAccountName = details.accountName();
		this.virtualAccountBank = details.bankName();
		this.virtualUpiId = details.upiId();
	}

	/** Where to pay, for a virtual-account payment; otherwise null. */
	public PaymentProvider.VirtualAccountDetails virtualAccount() {
		return virtualAccountNumber == null ? null : new PaymentProvider.VirtualAccountDetails(virtualAccountNumber,
				virtualAccountIfsc, virtualAccountName, virtualAccountBank, virtualUpiId);
	}

	/**
	 * Records that the money arrived. {@code accepted} says whether it pays the order; otherwise it
	 * must be returned to the investor.
	 */
	public void settle(boolean accepted, String externalReference, UUID confirmedBy, String note, Instant now) {
		if (status.isSettled()) {
			throw new IllegalStateException("Payment already settled");
		}
		this.status = accepted ? PaymentStatus.SUCCEEDED : PaymentStatus.REFUND_REQUIRED;
		this.externalReference = externalReference;
		this.confirmedBy = confirmedBy;
		this.failureReason = note;
		this.settledAt = now;
	}

	/**
	 * Records how the investor says they paid a bank payment. They may correct the details until
	 * finance has settled the payment.
	 */
	public void submitDeposit(UUID companyBankAccountId, DepositMode mode, String reference, Instant now) {
		requireStatus(PaymentStatus.PENDING);
		if (method != PaymentMethod.BANK_TRANSFER) {
			throw new IllegalStateException("Only bank payments have deposit details");
		}
		this.companyBankAccountId = companyBankAccountId;
		this.depositMode = mode;
		this.depositReference = reference;
		this.depositSubmittedAt = now;
	}

	/**
	 * Records the receipt number the investor was given for cash paid at the office. They may correct it until
	 * finance has settled the payment.
	 */
	public void submitReceipt(String receiptNumber, Instant now) {
		requireStatus(PaymentStatus.PENDING);
		if (method != PaymentMethod.OFFICE_CASH) {
			throw new IllegalStateException("Only office cash payments have a receipt number");
		}
		this.receiptNumber = receiptNumber;
		this.receiptSubmittedAt = now;
	}

	/** A branch took the cash. It is in that branch's book; Head Office still confirms the payment. */
	public void takeCash(UUID branchId, UUID receivedBy, String receiptNumber, Instant now) {
		submitReceipt(receiptNumber, now);
		this.cashBranchId = branchId;
		this.cashReceivedBy = receivedBy;
	}

	/** Sets where the cash is brought, before it is first saved. */
	public void collectAt(UUID branchId) {
		this.collectBranchId = branchId;
	}

	public UUID getCollectBranchId() {
		return collectBranchId;
	}

	/** Whether a branch holds this payment's cash. */
	public boolean isCashAtBranch() {
		return cashBranchId != null;
	}

	/** Head Office lets the branch hand the cash back; it is refunded once handed over. */
	public void authorizeRefund(UUID actorId, String reason, Instant now) {
		requireStatus(PaymentStatus.REFUND_REQUIRED);
		this.refundAuthorizedBy = actorId;
		this.refundAuthorizedAt = now;
		this.refundReason = reason;
	}

	public UUID getCashBranchId() {
		return cashBranchId;
	}

	public UUID getCashReceivedBy() {
		return cashReceivedBy;
	}

	public UUID getRefundAuthorizedBy() {
		return refundAuthorizedBy;
	}

	public Instant getRefundAuthorizedAt() {
		return refundAuthorizedAt;
	}

	public boolean hasDepositDetails() {
		return depositSubmittedAt != null;
	}

	public void fail(String reason) {
		requireStatus(PaymentStatus.PENDING);
		this.status = PaymentStatus.FAILED;
		this.failureReason = reason;
	}

	public void cancel(String reason) {
		requireStatus(PaymentStatus.PENDING);
		this.status = PaymentStatus.CANCELLED;
		this.failureReason = reason;
	}

	public void markRefunded(UUID actorId, String reference, String reason, Instant now) {
		requireStatus(PaymentStatus.REFUND_REQUIRED);
		this.status = PaymentStatus.REFUNDED;
		this.refundedBy = actorId;
		this.refundReference = reference;
		this.refundReason = reason;
		this.refundedAt = now;
	}

	private void requireStatus(PaymentStatus expected) {
		if (status != expected) {
			throw new IllegalStateException("Payment is " + status + ", expected " + expected);
		}
	}

	public Money amount() {
		return Money.of(amount, Currency.getInstance(currency));
	}

	public UUID getOrderId() {
		return orderId;
	}

	/** A finance member takes the task of confirming or rejecting this payment. */
	public void takeTask(UUID assignee, Instant now) {
		this.taskAssigneeId = assignee;
		this.taskAssignedAt = now;
	}

	/** The task goes back to the queue, for another finance member to take. */
	public void releaseTask() {
		this.taskAssigneeId = null;
		this.taskAssignedAt = null;
	}

	public UUID getTaskAssigneeId() {
		return taskAssigneeId;
	}

	public Instant getTaskAssignedAt() {
		return taskAssignedAt;
	}

	public UUID getUserId() {
		return userId;
	}

	public PaymentMethod getMethod() {
		return method;
	}

	public String getProvider() {
		return provider;
	}

	public String getProviderReference() {
		return providerReference;
	}

	public PaymentStatus getStatus() {
		return status;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public String getFailureReason() {
		return failureReason;
	}

	public String getExternalReference() {
		return externalReference;
	}

	public UUID getConfirmedBy() {
		return confirmedBy;
	}

	public Instant getSettledAt() {
		return settledAt;
	}

	public Instant getRefundedAt() {
		return refundedAt;
	}

	public String getRefundReference() {
		return refundReference;
	}

	public String getRefundReason() {
		return refundReason;
	}

	public UUID getCompanyBankAccountId() {
		return companyBankAccountId;
	}

	public DepositMode getDepositMode() {
		return depositMode;
	}

	public String getDepositReference() {
		return depositReference;
	}

	public Instant getDepositSubmittedAt() {
		return depositSubmittedAt;
	}

	public String getReceiptNumber() {
		return receiptNumber;
	}

	public Instant getReceiptSubmittedAt() {
		return receiptSubmittedAt;
	}


}
