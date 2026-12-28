package com.sealease.backend.payment.dto;

import com.sealease.backend.common.api.Assignee;
import com.sealease.backend.common.money.MoneyResponse;
import com.sealease.backend.payment.entity.Payment;
import com.sealease.backend.payment.entity.PaymentMethod;
import com.sealease.backend.payment.entity.PaymentStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * @param bankTransfer how to pay, while a bank transfer is pending
 * @param deposit      how the investor says they paid a bank payment, once submitted
 * @param officeCash   how to pay, while a payment in cash at the office is pending
 * @param receiptNumber the receipt number the investor gave for cash paid at the office, once submitted
 * @param cashBranch   the branch that took the cash, when one did
 * @param cashReceivedBy who took it there; staff views only
 * @param refundAuthorizedAt when Head Office let the branch hand the cash back
 * @param checkout     how to open the gateway's checkout, while a gateway payment is pending
 * @param virtualAccount where to pay, while a virtual-account payment is pending
 */
public record PaymentResponse(
		UUID id,
		UUID orderId,
		String orderNumber,
		UUID userId,
		PaymentMethod method,
		String provider,
		String providerReference,
		MoneyResponse amount,
		PaymentStatus status,
		String failureReason,
		String externalReference,
		Instant settledAt,
		Instant refundedAt,
		String refundReference,
		String refundReason,
		Instant createdAt,
		BankTransferInstructions bankTransfer,
		DepositDetails deposit,
		OfficeCashInstructions officeCash,
		String receiptNumber,
		Instant receiptSubmittedAt,
		String cashBranch,
		String cashReceivedBy,
		Instant refundAuthorizedAt,
		CheckoutInstructions checkout,
		VirtualAccountInstructions virtualAccount,
		Assignee assignee) {

	public static PaymentResponse from(Payment p, String orderNumber, BankTransferInstructions bankTransfer,
			DepositDetails deposit, OfficeCashInstructions officeCash, CheckoutInstructions checkout,
			VirtualAccountInstructions virtualAccount, String cashBranch) {
		return new PaymentResponse(p.getId(), p.getOrderId(), orderNumber, p.getUserId(), p.getMethod(), p.getProvider(),
				p.getProviderReference(), MoneyResponse.from(p.amount()), p.getStatus(), p.getFailureReason(),
				p.getExternalReference(), p.getSettledAt(), p.getRefundedAt(), p.getRefundReference(), p.getRefundReason(),
				p.getCreatedAt(), bankTransfer, deposit, officeCash, p.getReceiptNumber(), p.getReceiptSubmittedAt(),
				cashBranch, null, p.getRefundAuthorizedAt(), checkout,
				virtualAccount, null);
	}

	/** Staff views say who is confirming the payment, and who took its cash; investors' views do not. */
	public PaymentResponse forStaff(Assignee assignee, String cashReceivedBy) {
		return new PaymentResponse(id, orderId, orderNumber, userId, method, provider, providerReference, amount, status,
				failureReason, externalReference, settledAt, refundedAt, refundReference, refundReason, createdAt,
				bankTransfer, deposit, officeCash, receiptNumber, receiptSubmittedAt, cashBranch, cashReceivedBy,
				refundAuthorizedAt, checkout, virtualAccount, assignee);
	}

}
