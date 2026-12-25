-- A payout run waits for someone other than who made it. Its withdrawals hold the money meanwhile, and are put in
-- batches to pay only once the run is approved. Runs made before this were paid without approval: they count as approved.
ALTER TABLE withdrawal_runs
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'APPROVED',
    ADD COLUMN decided_by UUID REFERENCES users (id),
    ADD COLUMN decided_at TIMESTAMPTZ,
    ADD COLUMN decision_reason VARCHAR(500);
ALTER TABLE withdrawal_runs ALTER COLUMN status DROP DEFAULT;

ALTER TABLE withdrawal_runs DROP CONSTRAINT withdrawal_runs_counts_chk;
ALTER TABLE withdrawal_runs
    ADD CONSTRAINT withdrawal_runs_counts_chk CHECK (bank_count >= 0 AND cash_count >= 0 AND
        CASE WHEN status = 'APPROVED'
             THEN (bank_count > 0) = (bank_batch_id IS NOT NULL) AND (cash_count > 0) = (cash_batch_id IS NOT NULL)
             ELSE bank_batch_id IS NULL AND cash_batch_id IS NULL END),
    ADD CONSTRAINT withdrawal_runs_status_chk CHECK (status IN ('PENDING_APPROVAL', 'APPROVED', 'REJECTED')),
    ADD CONSTRAINT withdrawal_runs_decided_chk CHECK ((decided_by IS NULL) = (decided_at IS NULL)
        AND (status <> 'PENDING_APPROVAL' OR decided_by IS NULL)
        AND (status <> 'REJECTED' OR (decided_by IS NOT NULL AND decision_reason IS NOT NULL))),
    -- Two people for every run, whatever the application does.
    ADD CONSTRAINT withdrawal_runs_separation_chk CHECK (decided_by IS NULL OR decided_by <> triggered_by);

CREATE INDEX withdrawal_runs_pending_idx ON withdrawal_runs (run_at) WHERE status = 'PENDING_APPROVAL';

ALTER TABLE withdrawals ADD COLUMN run_id UUID;
CREATE INDEX withdrawals_run_idx ON withdrawals (run_id) WHERE run_id IS NOT NULL;
