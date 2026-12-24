package com.sealease.backend.ledger.service;

/**
 * Ledger account types. Stored by name, so constants must never be renamed once released.
 * {@link #normalBalance} is the side that increases the account: balances are reported positive
 * on that side.
 */
public enum AccountType {

	/** Asset: the client-money bank account withdrawals are paid out of. */
	RENTAL_CASH(Direction.DEBIT, false),
	/**
	 * Liability: earnings owed to one investor, withdrawable later: rent on units paid by bank, and manual
	 * adjustments. Paid into a bank account ({@link EarningsBalance#RENT_BANK}).
	 */
	INVESTOR_EARNINGS(Direction.CREDIT, true),
	/** Liability: rent owed to one investor on units paid in cash at the office; collected in cash there. */
	INVESTOR_CASH_EARNINGS(Direction.CREDIT, true),
	/** Liability: referral commission owed to one investor; withdrawn by bank or in cash, as they choose. */
	INVESTOR_REFERRAL_EARNINGS(Direction.CREDIT, true),
	/** Expense: manual corrections credited to (or recovered from) investors. */
	PLATFORM_ADJUSTMENTS(Direction.DEBIT, false),
	/** Expense: referral commissions paid to uplines on their downline's rental income. */
	PLATFORM_REFERRAL_EXPENSE(Direction.DEBIT, false),
	/** Liability: withdrawals requested and not yet paid out or returned; reserved so they cannot be spent twice. */
	WITHDRAWALS_IN_TRANSIT(Direction.CREDIT, false),
	/** Expense: the monthly rent paid to investors on their units. */
	PLATFORM_RENT_EXPENSE(Direction.DEBIT, false),
	/** Expense: the monthly part of their capital returned to investors. */
	PLATFORM_CAPITAL_RETURNS(Direction.DEBIT, false),
	/** Revenue: charges the company keeps from withdrawals, taken when the withdrawal is paid. */
	WITHDRAWAL_FEE_INCOME(Direction.CREDIT, false),
	/** Liability: tax withheld from withdrawals, owed to the tax authority. */
	TAX_WITHHELD(Direction.CREDIT, false),
	/** Asset: money received from investors for their investments (bank, cash at the office or the gateway). */
	DEPOSITS_RECEIVED(Direction.DEBIT, false),
	/** Liability: what investors paid for the units they hold. */
	INVESTOR_PRINCIPAL(Direction.CREDIT, false),
	/** Liability: money received that cannot pay for an investment and must be returned to the investor. */
	DEPOSITS_TO_REFUND(Direction.CREDIT, false),
	/** Asset: cash held at all branches, Head Office included; each branch's share is in its cash book. */
	BRANCH_CASH(Direction.DEBIT, false),
	/** Asset: cash that left a branch or the bank and is not counted in at the other end yet. */
	CASH_IN_TRANSIT(Direction.DEBIT, false),
	/** Expense: what branches spent in cash. */
	BRANCH_EXPENSES(Direction.DEBIT, false),
	/** Expense: cash found missing (or, as a credit, found over) and opening cash, each approved by Head Office. */
	CASH_DIFFERENCES(Direction.DEBIT, false),
	/** Liability: cash a branch took for investments that Head Office has not confirmed yet. */
	CASH_TO_CONFIRM(Direction.CREDIT, false);

	private final Direction normalBalance;
	private final boolean perInvestor;

	AccountType(Direction normalBalance, boolean perInvestor) {
		this.normalBalance = normalBalance;
		this.perInvestor = perInvestor;
	}

	public Direction normalBalance() {
		return normalBalance;
	}

	public boolean isPerInvestor() {
		return perInvestor;
	}

}
