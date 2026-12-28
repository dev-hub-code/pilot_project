-- The branch that takes or pays an investor's cash is fixed when the payment or withdrawal is made, so moving the investor,
-- or switching a branch's cash off, never sends money elsewhere on its own. Null: Head Office's own procedure at the
-- office. Only Head Office changes it, with a reason.
ALTER TABLE withdrawals
    ADD COLUMN payout_branch_id uuid REFERENCES branches (id),
    ADD CONSTRAINT withdrawals_payout_branch_chk CHECK (payout_branch_id IS NULL OR payout_method = 'OFFICE_CASH');
ALTER TABLE payments
    ADD COLUMN collect_branch_id uuid REFERENCES branches (id),
    ADD CONSTRAINT payments_collect_branch_chk CHECK (collect_branch_id IS NULL OR method = 'OFFICE_CASH');

-- What is under way keeps the branch that handles it today; what is done, the branch that did it.
UPDATE withdrawals w SET payout_branch_id = c.branch_id FROM investor_cash c WHERE c.withdrawal_id = w.id;
UPDATE withdrawals w SET payout_branch_id = b.id
FROM investor_branches ib JOIN branches b ON b.id = ib.branch_id AND b.active AND b.cash_payouts
WHERE ib.user_id = w.user_id AND ib.to_at IS NULL AND w.payout_method = 'OFFICE_CASH' AND w.payout_branch_id IS NULL
  AND w.status NOT IN ('PAID', 'RETURNED', 'REJECTED', 'CANCELLED');
UPDATE payments SET collect_branch_id = cash_branch_id WHERE cash_branch_id IS NOT NULL;
UPDATE payments p SET collect_branch_id = b.id
FROM investor_branches ib JOIN branches b ON b.id = ib.branch_id AND b.active AND b.cash_collections
WHERE ib.user_id = p.user_id AND ib.to_at IS NULL AND p.method = 'OFFICE_CASH' AND p.status = 'PENDING'
  AND p.collect_branch_id IS NULL AND p.receipt_number IS NULL;

CREATE INDEX withdrawals_payout_branch_idx ON withdrawals (payout_branch_id, status) WHERE payout_branch_id IS NOT NULL;
CREATE INDEX payments_collect_branch_idx ON payments (collect_branch_id, status) WHERE collect_branch_id IS NOT NULL;
