package com.sealease.backend.privacy.retention;

/** What still binds an account to the company, as SQL over {@code u.id}: while any of it is true, its data stays. */
final class AccountTies {

	static final String ANY = """
			(EXISTS (SELECT 1 FROM holdings h WHERE h.user_id = u.id AND h.status <> 'MATURED')
			 OR EXISTS (SELECT 1 FROM withdrawals w WHERE w.user_id = u.id AND w.closed_at IS NULL)
			 OR EXISTS (SELECT 1 FROM orders o WHERE o.user_id = u.id AND o.status = 'PENDING_PAYMENT')
			 OR EXISTS (SELECT 1 FROM payments p WHERE p.user_id = u.id AND p.status = 'REFUND_REQUIRED')
			 OR EXISTS (SELECT 1 FROM ledger_accounts a JOIN ledger_account_totals t ON t.account_id = a.id
			            WHERE a.owner_user_id = u.id GROUP BY a.id
			            HAVING sum(CASE t.direction WHEN 'CREDIT' THEN t.total ELSE -t.total END) <> 0))""";

	private AccountTies() {
	}

}
