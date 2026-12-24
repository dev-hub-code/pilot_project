-- Investors' cash at branches: received, paid out and handed back, each in the branch's cash book at once.

-- Off until Head Office switches a branch on; it then needs a cash limit and a limit per investor.
ALTER TABLE branches
    ADD COLUMN cash_collections boolean DEFAULT false NOT NULL,
    ADD COLUMN cash_payouts boolean DEFAULT false NOT NULL,
    ADD COLUMN investor_daily_cash_limit numeric(19,4),
    ADD CONSTRAINT branches_investor_cash_limit_chk CHECK (investor_daily_cash_limit IS NULL OR investor_daily_cash_limit > 0),
    ADD CONSTRAINT branches_cash_switches_chk CHECK (NOT (cash_collections OR cash_payouts)
        OR (cash_limit IS NOT NULL AND investor_daily_cash_limit IS NOT NULL));

-- Which branch holds a payment's cash, and Head Office's leave to hand it back.
ALTER TABLE payments
    ADD COLUMN cash_branch_id uuid REFERENCES branches (id),
    ADD COLUMN cash_received_by uuid REFERENCES users (id),
    ADD COLUMN refund_authorized_by uuid REFERENCES users (id),
    ADD COLUMN refund_authorized_at timestamp with time zone,
    ADD CONSTRAINT payments_cash_received_chk CHECK ((cash_branch_id IS NULL) = (cash_received_by IS NULL)
        AND (cash_branch_id IS NULL OR (method = 'OFFICE_CASH' AND receipt_number IS NOT NULL))),
    ADD CONSTRAINT payments_refund_authorized_chk CHECK ((refund_authorized_by IS NULL) = (refund_authorized_at IS NULL)
        AND (refund_authorized_by IS NULL OR cash_branch_id IS NOT NULL)),
    -- Whoever took the cash does not confirm it.
    ADD CONSTRAINT payments_cash_two_people_chk CHECK (cash_received_by IS NULL OR confirmed_by IS NULL
        OR confirmed_by <> cash_received_by);
CREATE INDEX payments_cash_branch_idx ON payments (cash_branch_id, status) WHERE cash_branch_id IS NOT NULL;

CREATE SEQUENCE investor_cash_number_seq START WITH 100001;

CREATE TABLE investor_cash (
    id uuid NOT NULL,
    reference character varying(20) NOT NULL,
    kind character varying(20) NOT NULL,
    branch_id uuid NOT NULL REFERENCES branches (id),
    user_id uuid NOT NULL REFERENCES users (id),
    payment_id uuid REFERENCES payments (id),
    withdrawal_id uuid REFERENCES withdrawals (id),
    amount numeric(19,4) NOT NULL,
    currency character varying(3) NOT NULL,
    identity_document character varying(20),
    note character varying(500),
    recorded_by uuid NOT NULL REFERENCES users (id),
    recorded_at timestamp with time zone NOT NULL,
    CONSTRAINT investor_cash_pkey PRIMARY KEY (id),
    CONSTRAINT investor_cash_reference_uk UNIQUE (reference),
    -- Cash for one payment is taken once and handed back once; a withdrawal is paid once.
    CONSTRAINT investor_cash_payment_uk UNIQUE (payment_id, kind),
    CONSTRAINT investor_cash_withdrawal_uk UNIQUE (withdrawal_id),
    CONSTRAINT investor_cash_amount_chk CHECK (amount > 0),
    CONSTRAINT investor_cash_own_chk CHECK (user_id <> recorded_by),
    CONSTRAINT investor_cash_kind_chk CHECK (CASE kind
        WHEN 'INVESTOR_IN' THEN payment_id IS NOT NULL AND withdrawal_id IS NULL
        WHEN 'INVESTOR_REFUND' THEN payment_id IS NOT NULL AND withdrawal_id IS NULL AND identity_document IS NOT NULL
        WHEN 'INVESTOR_OUT' THEN withdrawal_id IS NOT NULL AND payment_id IS NULL AND identity_document IS NOT NULL
        ELSE FALSE END),
    CONSTRAINT investor_cash_identity_chk CHECK (identity_document IN
        ('PAN', 'AADHAAR', 'PASSPORT', 'DRIVING_LICENCE', 'VOTER_ID'))
);
CREATE INDEX investor_cash_branch_idx ON investor_cash (branch_id, recorded_at DESC);
CREATE INDEX investor_cash_user_idx ON investor_cash (user_id, kind, recorded_at);
CREATE TRIGGER investor_cash_immutable BEFORE DELETE OR UPDATE ON investor_cash FOR EACH ROW EXECUTE FUNCTION forbid_mutation();

ALTER TABLE branch_cash_entries ADD COLUMN investor_cash_id uuid UNIQUE REFERENCES investor_cash (id),
    ADD CONSTRAINT branch_cash_entries_source_chk CHECK (num_nonnulls(movement_id, investor_cash_id) = 1);

-- Cash taken at a branch and not confirmed by Head Office yet: the company holds it and owes it.
ALTER TABLE ledger_accounts DROP CONSTRAINT ledger_accounts_type_chk;
ALTER TABLE ledger_accounts ADD CONSTRAINT ledger_accounts_type_chk CHECK (account_type IN (
    'RENTAL_CASH', 'INVESTOR_EARNINGS', 'INVESTOR_CASH_EARNINGS', 'INVESTOR_REFERRAL_EARNINGS',
    'PLATFORM_ADJUSTMENTS', 'PLATFORM_REFERRAL_EXPENSE', 'WITHDRAWALS_IN_TRANSIT', 'PLATFORM_RENT_EXPENSE',
    'PLATFORM_CAPITAL_RETURNS', 'WITHDRAWAL_FEE_INCOME', 'TAX_WITHHELD', 'DEPOSITS_RECEIVED', 'INVESTOR_PRINCIPAL',
    'DEPOSITS_TO_REFUND', 'BRANCH_CASH', 'CASH_IN_TRANSIT', 'BRANCH_EXPENSES', 'CASH_DIFFERENCES',
    'CASH_TO_CONFIRM'));
ALTER TABLE ledger_transactions DROP CONSTRAINT ledger_transactions_type_chk;
ALTER TABLE ledger_transactions ADD CONSTRAINT ledger_transactions_type_chk CHECK (transaction_type IN (
    'INVESTOR_PAYOUT', 'ADJUSTMENT', 'REFERRAL_COMMISSION', 'WITHDRAWAL_RESERVE', 'WITHDRAWAL_RELEASE',
    'WITHDRAWAL_PAYOUT', 'DEPOSIT_RECEIVED', 'DEPOSIT_REFUNDED', 'REINVESTMENT', 'EARLY_EXIT_SETTLEMENT',
    'BRANCH_CASH_SENT', 'BRANCH_CASH_ARRIVED', 'BRANCH_CASH_RETURNED', 'BRANCH_EXPENSE', 'BRANCH_CASH_ADJUSTMENT',
    'INVESTOR_CASH_RECEIVED'));
