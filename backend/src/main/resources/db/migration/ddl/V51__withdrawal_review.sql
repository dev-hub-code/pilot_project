-- Reviewing a withdrawal and approving it are now separate jobs. A reviewer forwards a request once it is checked; it
-- then waits in PENDING_APPROVAL for its first approval, and for a second one when it needs two.
ALTER TABLE withdrawals
    ADD COLUMN reviewed_by uuid,
    ADD COLUMN reviewed_at timestamp with time zone,
    ADD CONSTRAINT withdrawals_reviewed_by_fkey FOREIGN KEY (reviewed_by) REFERENCES users (id),
    ADD CONSTRAINT withdrawals_reviewed_chk CHECK ((reviewed_by IS NULL) = (reviewed_at IS NULL)),
    -- Whoever reviewed it approves neither the first nor the second time, and never their own money.
    ADD CONSTRAINT withdrawals_reviewer_not_approver_chk CHECK (reviewed_by IS NULL OR (reviewed_by <> user_id
        AND first_approved_by IS DISTINCT FROM reviewed_by AND second_approved_by IS DISTINCT FROM reviewed_by));

-- A request resumed from hold after its first approval used to go back to review; it is waiting for its second approval.
WITH moved AS (
    UPDATE withdrawals SET status = 'PENDING_APPROVAL', review_assignee_id = NULL, review_assigned_at = NULL
    WHERE status = 'UNDER_REVIEW' AND first_approved_by IS NOT NULL
    RETURNING id
)
INSERT INTO withdrawal_events (id, withdrawal_id, from_status, to_status, actor_id, reason, visible_to_investor, created_at)
SELECT gen_random_uuid(), id, 'UNDER_REVIEW', 'PENDING_APPROVAL', NULL, 'Waiting for its second approval', FALSE, now()
FROM moved;
