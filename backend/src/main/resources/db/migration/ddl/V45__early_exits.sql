-- Early exit from an investment. The investor asks (a ticket is opened, and the investment's returns, with the
-- uplines' commission on them, are held back); support hands the ticket to finance, finance offers a settlement
-- amount, and the investor accepts it (the investment ends and a withdrawal of the amount is made) or declines it
-- (the investment carries on, and the held-back returns are credited). Support may also turn the request down.
CREATE TABLE early_exits (
    id uuid NOT NULL,
    holding_id uuid NOT NULL,
    user_id uuid NOT NULL,
    ticket_id uuid NOT NULL,
    status character varying(20) NOT NULL,
    reason character varying(1000) NOT NULL,
    requested_at timestamp with time zone NOT NULL,
    offer_amount numeric(19,4),
    currency character varying(3),
    offer_note character varying(1000),
    offered_by uuid,
    offered_at timestamp with time zone,
    decided_by uuid,
    decided_at timestamp with time zone,
    decision_note character varying(1000),
    withdrawal_id uuid,
    CONSTRAINT early_exits_pkey PRIMARY KEY (id),
    CONSTRAINT early_exits_holding_id_fkey FOREIGN KEY (holding_id) REFERENCES holdings(id),
    CONSTRAINT early_exits_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT early_exits_ticket_id_fkey FOREIGN KEY (ticket_id) REFERENCES support_tickets(id),
    CONSTRAINT early_exits_offered_by_fkey FOREIGN KEY (offered_by) REFERENCES users(id),
    CONSTRAINT early_exits_decided_by_fkey FOREIGN KEY (decided_by) REFERENCES users(id),
    CONSTRAINT early_exits_status_chk CHECK (status IN ('REQUESTED', 'OFFERED', 'ACCEPTED', 'DECLINED', 'REJECTED')),
    CONSTRAINT early_exits_offer_chk CHECK ((offer_amount IS NULL) = (offered_at IS NULL)
        AND (offer_amount IS NULL) = (currency IS NULL) AND (offer_amount IS NULL OR offer_amount > 0)),
    CONSTRAINT early_exits_offered_chk CHECK (status NOT IN ('OFFERED', 'ACCEPTED') OR offer_amount IS NOT NULL),
    CONSTRAINT early_exits_decided_chk CHECK ((status IN ('REQUESTED', 'OFFERED')) = (decided_at IS NULL)),
    CONSTRAINT early_exits_withdrawal_chk CHECK ((status = 'ACCEPTED') = (withdrawal_id IS NOT NULL))
);
-- At most one request in progress per investment; a ticket belongs to one request.
CREATE UNIQUE INDEX early_exits_one_open_uk ON early_exits (holding_id) WHERE status IN ('REQUESTED', 'OFFERED');
CREATE UNIQUE INDEX early_exits_ticket_uk ON early_exits (ticket_id);
CREATE INDEX early_exits_user_idx ON early_exits (user_id, requested_at DESC);

-- The settlement is paid by a withdrawal of its own: it does not count as the wallet's one withdrawal in progress.
ALTER TABLE withdrawals ADD COLUMN early_exit_id uuid;
ALTER TABLE withdrawals ADD CONSTRAINT withdrawals_early_exit_id_fkey FOREIGN KEY (early_exit_id) REFERENCES early_exits(id);
ALTER TABLE early_exits ADD CONSTRAINT early_exits_withdrawal_id_fkey FOREIGN KEY (withdrawal_id) REFERENCES withdrawals(id);
CREATE UNIQUE INDEX withdrawals_early_exit_uk ON withdrawals (early_exit_id) WHERE early_exit_id IS NOT NULL;
DROP INDEX withdrawals_one_open_uk;
CREATE UNIQUE INDEX withdrawals_one_open_uk ON withdrawals (user_id, currency, balance) WHERE status IN
    ('SUBMITTED', 'UNDER_REVIEW', 'ON_HOLD', 'PENDING_APPROVAL', 'APPROVED', 'BATCHED', 'PROCESSING', 'FAILED')
    AND early_exit_id IS NULL;

-- An investment ended by early exit.
ALTER TABLE holdings ADD COLUMN exited_at timestamp with time zone;
ALTER TABLE holdings DROP CONSTRAINT holdings_status_chk;
ALTER TABLE holdings ADD CONSTRAINT holdings_status_chk CHECK (status IN ('AWAITING_ACCEPTANCE', 'ACTIVE', 'MATURED', 'EXITED'));
ALTER TABLE holdings ADD CONSTRAINT holdings_exited_chk CHECK ((status = 'EXITED') = (exited_at IS NOT NULL));

-- Its returns end where they were held back: a lease ended early is completed before its last hour is credited.
ALTER TABLE rent_accruals DROP CONSTRAINT rent_accruals_credited_chk;
ALTER TABLE rent_accruals ADD CONSTRAINT rent_accruals_credited_chk CHECK (credited_until >= starts_at
    AND credited_until <= ends_at AND credited_rent >= 0 AND credited_rent <= monthly_rent * tenure_months
    AND credited_capital >= 0 AND credited_capital <= capital_total
    AND (credited_until < ends_at OR completed_at IS NOT NULL));

-- The settlement credited to the investor's wallet, from which its withdrawal is then reserved.
ALTER TABLE ledger_transactions DROP CONSTRAINT ledger_transactions_type_chk;
ALTER TABLE ledger_transactions ADD CONSTRAINT ledger_transactions_type_chk CHECK (transaction_type IN
    ('INVESTOR_PAYOUT', 'ADJUSTMENT', 'REFERRAL_COMMISSION', 'WITHDRAWAL_RESERVE', 'WITHDRAWAL_RELEASE',
     'WITHDRAWAL_PAYOUT', 'DEPOSIT_RECEIVED', 'DEPOSIT_REFUNDED', 'REINVESTMENT', 'EARLY_EXIT_SETTLEMENT'));
