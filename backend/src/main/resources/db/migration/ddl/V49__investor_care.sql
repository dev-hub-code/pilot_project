-- What employees write about an investor. Internal: investors never see it. Deleted with the investor's profile.
CREATE TABLE investor_notes (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    author_id uuid NOT NULL,
    body character varying(2000) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    CONSTRAINT investor_notes_pkey PRIMARY KEY (id),
    CONSTRAINT investor_notes_user_id_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT investor_notes_author_id_fkey FOREIGN KEY (author_id) REFERENCES users (id)
);
CREATE INDEX investor_notes_user_idx ON investor_notes (user_id, created_at DESC);

-- Something to do with an investor by a day. It belongs to whoever added it; a colleague who sees the investor may finish it.
CREATE TABLE investor_follow_ups (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    subject character varying(200) NOT NULL,
    due_on date NOT NULL,
    created_by uuid NOT NULL,
    created_at timestamp with time zone NOT NULL,
    done_by uuid,
    done_at timestamp with time zone,
    outcome character varying(500),
    CONSTRAINT investor_follow_ups_pkey PRIMARY KEY (id),
    CONSTRAINT investor_follow_ups_user_id_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT investor_follow_ups_created_by_fkey FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT investor_follow_ups_done_by_fkey FOREIGN KEY (done_by) REFERENCES users (id),
    CONSTRAINT investor_follow_ups_done_chk CHECK ((done_at IS NULL) = (done_by IS NULL) AND (done_at IS NULL) = (outcome IS NULL))
);
CREATE INDEX investor_follow_ups_user_idx ON investor_follow_ups (user_id);
CREATE INDEX investor_follow_ups_open_idx ON investor_follow_ups (due_on) WHERE done_at IS NULL;

-- The branch working on a lead; null is Head Office.
ALTER TABLE leads ADD COLUMN branch_id uuid,
    ADD CONSTRAINT leads_branch_id_fkey FOREIGN KEY (branch_id) REFERENCES branches (id);
CREATE INDEX leads_branch_id_idx ON leads (branch_id) WHERE branch_id IS NOT NULL;
