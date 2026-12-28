package com.sealease.backend.ledger.service;

/** Stored by name, so constants must never be renamed once released. */
public enum TransactionType {
	INVESTOR_PAYOUT,
	ADJUSTMENT,
	REFERRAL_COMMISSION,
	WITHDRAWAL_RESERVE,
	WITHDRAWAL_RELEASE,
	WITHDRAWAL_PAYOUT,
	/** Money received for an investment (reference: the payment id). */
	DEPOSIT_RECEIVED,
	/** Money received for an investment that could not take it, paid back (reference: the payment id). */
	DEPOSIT_REFUNDED,
	/** An investor's earnings spent on an investment, paid from their available balance (reference: the payment id). */
	REINVESTMENT,
	/** An early exit's settlement credited to the investor's wallet (reference: the early exit's id). */
	EARLY_EXIT_SETTLEMENT,
	/** Branch cash (reference for all five: the cash movement's id): it left, arrived, or came back to the sender. */
	BRANCH_CASH_SENT,
	BRANCH_CASH_ARRIVED,
	BRANCH_CASH_RETURNED,
	BRANCH_EXPENSE,
	BRANCH_CASH_ADJUSTMENT,
	/** A branch took cash for a payment (reference: payment id); confirming or refusing it is DEPOSIT_RECEIVED. */
	INVESTOR_CASH_RECEIVED
}
