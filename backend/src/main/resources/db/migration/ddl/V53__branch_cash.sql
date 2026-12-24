-- Each branch's physical cash, Head Office's included: a book that is only ever added to, and the movements that need
-- somebody's approval or somebody else's count. Cash from and to investors joins the same book later.

-- The most cash a branch may hold. Until Head Office sets it, no cash is sent there.
ALTER TABLE branches ADD COLUMN cash_limit numeric(19,4),
    ADD CONSTRAINT branches_cash_limit_chk CHECK (cash_limit IS NULL OR cash_limit > 0);

CREATE SEQUENCE cash_movement_number_seq START WITH 100001;

CREATE TABLE cash_movements (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    reference character varying(20) DEFAULT 'CM-' || nextval('cash_movement_number_seq') NOT NULL,
    kind character varying(20) NOT NULL,
    status character varying(20) NOT NULL,
    from_branch_id uuid,
    from_bank_account_id uuid,
    to_branch_id uuid,
    to_bank_account_id uuid,
    amount numeric(19,4) NOT NULL,
    currency character varying(3) NOT NULL,
    category character varying(20),
    reason character varying(500) NOT NULL,
    idempotency_key character varying(100) NOT NULL,
    requested_by uuid NOT NULL,
    requested_at timestamp with time zone NOT NULL,
    decided_by uuid,
    decided_at timestamp with time zone,
    decision_note character varying(500),
    sent_by uuid,
    sent_at timestamp with time zone,
    sent_reference character varying(100),
    counted_by uuid,
    counted_at timestamp with time zone,
    counted_amount numeric(19,4),
    count_note character varying(500),
    resolved_by uuid,
    resolved_at timestamp with time zone,
    resolution_note character varying(500),
    arrived_amount numeric(19,4),
    closed_at timestamp with time zone,
    CONSTRAINT cash_movements_pkey PRIMARY KEY (id),
    CONSTRAINT cash_movements_reference_uk UNIQUE (reference),
    CONSTRAINT cash_movements_request_uk UNIQUE (requested_by, idempotency_key),
    CONSTRAINT cash_movements_from_branch_fkey FOREIGN KEY (from_branch_id) REFERENCES branches (id),
    CONSTRAINT cash_movements_to_branch_fkey FOREIGN KEY (to_branch_id) REFERENCES branches (id),
    CONSTRAINT cash_movements_from_bank_fkey FOREIGN KEY (from_bank_account_id) REFERENCES company_bank_accounts (id),
    CONSTRAINT cash_movements_to_bank_fkey FOREIGN KEY (to_bank_account_id) REFERENCES company_bank_accounts (id),
    CONSTRAINT cash_movements_requested_by_fkey FOREIGN KEY (requested_by) REFERENCES users (id),
    CONSTRAINT cash_movements_decided_by_fkey FOREIGN KEY (decided_by) REFERENCES users (id),
    CONSTRAINT cash_movements_sent_by_fkey FOREIGN KEY (sent_by) REFERENCES users (id),
    CONSTRAINT cash_movements_counted_by_fkey FOREIGN KEY (counted_by) REFERENCES users (id),
    CONSTRAINT cash_movements_resolved_by_fkey FOREIGN KEY (resolved_by) REFERENCES users (id),
    CONSTRAINT cash_movements_amount_chk CHECK (amount > 0 AND counted_amount >= 0 AND arrived_amount >= 0),
    CONSTRAINT cash_movements_status_chk CHECK (status IN
        ('REQUESTED', 'APPROVED', 'IN_TRANSIT', 'MISMATCH', 'COMPLETED', 'RETURNED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT cash_movements_category_chk CHECK ((kind = 'EXPENSE') = (category IS NOT NULL) AND (category IS NULL OR
        category IN ('OFFICE', 'UTILITIES', 'MAINTENANCE', 'TRAVEL', 'ADMINISTRATION', 'OTHER'))),
    -- Where each kind starts and ends. Funding gets its source when it is sent.
    CONSTRAINT cash_movements_ends_chk CHECK (CASE kind
        WHEN 'FUNDING' THEN to_branch_id IS NOT NULL AND to_bank_account_id IS NULL
            AND num_nonnulls(from_branch_id, from_bank_account_id) = CASE WHEN sent_by IS NULL THEN 0 ELSE 1 END
        WHEN 'TRANSFER' THEN from_branch_id IS NOT NULL AND to_branch_id IS NOT NULL
            AND num_nonnulls(from_bank_account_id, to_bank_account_id) = 0
        WHEN 'BANK_DEPOSIT' THEN from_branch_id IS NOT NULL AND to_bank_account_id IS NOT NULL
            AND num_nonnulls(from_bank_account_id, to_branch_id) = 0
        WHEN 'EXPENSE' THEN from_branch_id IS NOT NULL
            AND num_nonnulls(from_bank_account_id, to_branch_id, to_bank_account_id) = 0
        WHEN 'ADJUSTMENT' THEN num_nonnulls(from_branch_id, to_branch_id) = 1
            AND num_nonnulls(from_bank_account_id, to_bank_account_id) = 0
        ELSE FALSE END),
    CONSTRAINT cash_movements_two_places_chk CHECK (from_branch_id IS DISTINCT FROM to_branch_id),
    -- Asking, approving, sending and counting are different people's work.
    CONSTRAINT cash_movements_separate_people_chk CHECK (
        (decided_by IS NULL OR (decided_by <> requested_by AND sent_by IS DISTINCT FROM decided_by))
        AND (counted_by IS NULL OR counted_by <> sent_by)
        AND (resolved_by IS NULL OR (resolved_by <> sent_by AND resolved_by <> counted_by))),
    CONSTRAINT cash_movements_steps_chk CHECK (
        (decided_by IS NULL) = (decided_at IS NULL) AND (sent_by IS NULL) = (sent_at IS NULL)
        AND num_nonnulls(counted_by, counted_at, counted_amount) IN (0, 3) AND (resolved_by IS NULL) = (resolved_at IS NULL)
        AND (status IN ('COMPLETED', 'RETURNED', 'REJECTED', 'CANCELLED')) = (closed_at IS NOT NULL)
        AND (kind = 'BANK_DEPOSIT' OR status IN ('REQUESTED', 'CANCELLED') OR decided_by IS NOT NULL)
        AND (status NOT IN ('IN_TRANSIT', 'MISMATCH', 'RETURNED') OR sent_by IS NOT NULL)
        AND (status <> 'MISMATCH' OR counted_amount IS NOT NULL))
);
CREATE INDEX cash_movements_from_idx ON cash_movements (from_branch_id, status);
CREATE INDEX cash_movements_to_idx ON cash_movements (to_branch_id, status);
-- The same deposit slip or bank withdrawal is not entered twice.
CREATE UNIQUE INDEX cash_movements_slip_uk ON cash_movements (to_bank_account_id, lower(sent_reference))
    WHERE to_bank_account_id IS NOT NULL AND status <> 'RETURNED';
CREATE UNIQUE INDEX cash_movements_bank_withdrawal_uk ON cash_movements (from_bank_account_id, lower(sent_reference))
    WHERE from_bank_account_id IS NOT NULL AND status <> 'RETURNED';

-- The cash book. Mistakes are corrected with an approved adjustment, never by changing a line.
CREATE TABLE branch_cash_entries (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    branch_id uuid NOT NULL,
    seq bigint NOT NULL,
    day date NOT NULL,
    kind character varying(20) NOT NULL,
    cash_in boolean NOT NULL,
    amount numeric(19,4) NOT NULL,
    balance_after numeric(19,4) NOT NULL,
    currency character varying(3) NOT NULL,
    reference character varying(30) NOT NULL,
    particulars character varying(300) NOT NULL,
    movement_id uuid,
    created_by uuid NOT NULL,
    created_at timestamp with time zone NOT NULL,
    CONSTRAINT branch_cash_entries_pkey PRIMARY KEY (id),
    CONSTRAINT branch_cash_entries_seq_uk UNIQUE (branch_id, seq),
    CONSTRAINT branch_cash_entries_movement_uk UNIQUE (movement_id, branch_id, cash_in),
    CONSTRAINT branch_cash_entries_branch_fkey FOREIGN KEY (branch_id) REFERENCES branches (id),
    CONSTRAINT branch_cash_entries_movement_fkey FOREIGN KEY (movement_id) REFERENCES cash_movements (id),
    CONSTRAINT branch_cash_entries_created_by_fkey FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT branch_cash_entries_amount_chk CHECK (amount > 0),
    -- A branch cannot hand out cash it does not have.
    CONSTRAINT branch_cash_entries_balance_chk CHECK (balance_after >= 0)
);
CREATE INDEX branch_cash_entries_day_idx ON branch_cash_entries (branch_id, day, seq);
CREATE TRIGGER branch_cash_entries_immutable BEFORE DELETE OR UPDATE ON branch_cash_entries
    FOR EACH ROW EXECUTE FUNCTION forbid_mutation();

-- Every line continues the one before it: next number, right balance, never an earlier day.
CREATE FUNCTION branch_cash_entry_follows() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    last record;
BEGIN
    SELECT seq, balance_after, day INTO last FROM branch_cash_entries WHERE branch_id = NEW.branch_id ORDER BY seq DESC LIMIT 1;
    IF NEW.seq <> coalesce(last.seq, 0) + 1
        OR NEW.balance_after <> coalesce(last.balance_after, 0) + (CASE WHEN NEW.cash_in THEN NEW.amount ELSE -NEW.amount END)
        OR NEW.day < last.day THEN
        RAISE EXCEPTION 'Cash book entry % does not follow the last one', NEW.reference USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER branch_cash_entries_follow BEFORE INSERT ON branch_cash_entries
    FOR EACH ROW EXECUTE FUNCTION branch_cash_entry_follows();

-- Cash at branches, cash on its way, what branches spent, and cash found missing or over.
ALTER TABLE ledger_accounts DROP CONSTRAINT ledger_accounts_type_chk;
ALTER TABLE ledger_accounts ADD CONSTRAINT ledger_accounts_type_chk CHECK (account_type IN (
    'RENTAL_CASH', 'INVESTOR_EARNINGS', 'INVESTOR_CASH_EARNINGS', 'INVESTOR_REFERRAL_EARNINGS',
    'PLATFORM_ADJUSTMENTS', 'PLATFORM_REFERRAL_EXPENSE', 'WITHDRAWALS_IN_TRANSIT', 'PLATFORM_RENT_EXPENSE',
    'PLATFORM_CAPITAL_RETURNS', 'WITHDRAWAL_FEE_INCOME', 'TAX_WITHHELD', 'DEPOSITS_RECEIVED', 'INVESTOR_PRINCIPAL',
    'DEPOSITS_TO_REFUND', 'BRANCH_CASH', 'CASH_IN_TRANSIT', 'BRANCH_EXPENSES', 'CASH_DIFFERENCES'));
ALTER TABLE ledger_transactions DROP CONSTRAINT ledger_transactions_type_chk;
ALTER TABLE ledger_transactions ADD CONSTRAINT ledger_transactions_type_chk CHECK (transaction_type IN (
    'INVESTOR_PAYOUT', 'ADJUSTMENT', 'REFERRAL_COMMISSION', 'WITHDRAWAL_RESERVE', 'WITHDRAWAL_RELEASE',
    'WITHDRAWAL_PAYOUT', 'DEPOSIT_RECEIVED', 'DEPOSIT_REFUNDED', 'REINVESTMENT', 'EARLY_EXIT_SETTLEMENT',
    'BRANCH_CASH_SENT', 'BRANCH_CASH_ARRIVED', 'BRANCH_CASH_RETURNED', 'BRANCH_EXPENSE', 'BRANCH_CASH_ADJUSTMENT'));
