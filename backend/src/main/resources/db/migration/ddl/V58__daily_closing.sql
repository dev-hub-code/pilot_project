-- The end of a branch's day: the cash book against the notes counted. It locks the day; only Head Office reopens it.
CREATE TABLE branch_day_closings (
    id uuid NOT NULL,
    branch_id uuid NOT NULL REFERENCES branches (id),
    day date NOT NULL,
    -- The last line of the book it covers.
    book_seq bigint NOT NULL,
    opening numeric(19,4) NOT NULL,
    cash_in numeric(19,4) NOT NULL,
    cash_out numeric(19,4) NOT NULL,
    expected numeric(19,4) NOT NULL,
    -- Differences of earlier closings that nobody has settled yet, so the same missing note is not reported twice.
    carried numeric(19,4) NOT NULL,
    -- How many notes of 500, 200, 100, 50, 20 and 10; coins as an amount.
    notes integer[] NOT NULL,
    coins numeric(19,4) NOT NULL,
    counted numeric(19,4) NOT NULL,
    difference numeric(19,4) GENERATED ALWAYS AS (counted - expected - carried) STORED,
    currency character varying(3) NOT NULL,
    explanation character varying(500),
    status character varying(20) NOT NULL,
    submitted_by uuid NOT NULL REFERENCES users (id),
    submitted_at timestamp with time zone NOT NULL,
    decided_by uuid REFERENCES users (id),
    decided_at timestamp with time zone,
    decision_note character varying(500),
    -- The correction that settled the difference.
    movement_id uuid UNIQUE REFERENCES cash_movements (id),
    reopened_by uuid REFERENCES users (id),
    reopened_at timestamp with time zone,
    reopen_reason character varying(500),
    CONSTRAINT branch_day_closings_pkey PRIMARY KEY (id),
    CONSTRAINT branch_day_closings_status_chk CHECK (status IN ('SUBMITTED', 'ACCEPTED', 'SETTLED', 'REOPENED')),
    CONSTRAINT branch_day_closings_expected_chk CHECK (expected = opening + cash_in - cash_out),
    CONSTRAINT branch_day_closings_counted_chk CHECK (cardinality(notes) = 6 AND 0 <= ALL (notes) AND coins >= 0
        AND counted = 500 * notes[1] + 200 * notes[2] + 100 * notes[3] + 50 * notes[4] + 20 * notes[5] + 10 * notes[6] + coins),
    -- A difference is always explained, and is settled by a correction in the book, never just accepted.
    CONSTRAINT branch_day_closings_difference_chk CHECK (difference = 0 OR (explanation IS NOT NULL AND status <> 'ACCEPTED')),
    CONSTRAINT branch_day_closings_settled_chk CHECK ((status = 'SETTLED') = (movement_id IS NOT NULL)),
    CONSTRAINT branch_day_closings_decided_chk CHECK ((decided_by IS NULL) = (decided_at IS NULL)
        AND (status NOT IN ('ACCEPTED', 'SETTLED') OR decided_by IS NOT NULL)),
    CONSTRAINT branch_day_closings_reopened_chk CHECK (num_nonnulls(reopened_by, reopened_at, reopen_reason) IN (0, 3)
        AND (status = 'REOPENED') = (reopened_by IS NOT NULL)),
    CONSTRAINT branch_day_closings_two_people_chk CHECK (decided_by IS DISTINCT FROM submitted_by
        AND reopened_by IS DISTINCT FROM submitted_by)
);
CREATE UNIQUE INDEX branch_day_closings_day_uk ON branch_day_closings (branch_id, day) WHERE status <> 'REOPENED';
CREATE INDEX branch_day_closings_open_idx ON branch_day_closings (branch_id) WHERE status = 'SUBMITTED';

-- What was counted is history: only the decision on it is added.
CREATE FUNCTION branch_day_closing_kept() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' OR OLD.status IN ('SETTLED', 'REOPENED')
        OR (OLD.branch_id, OLD.day, OLD.book_seq, OLD.opening, OLD.cash_in, OLD.cash_out, OLD.expected, OLD.carried, OLD.notes,
            OLD.coins, OLD.counted, OLD.explanation, OLD.submitted_by, OLD.submitted_at)
        IS DISTINCT FROM (NEW.branch_id, NEW.day, NEW.book_seq, NEW.opening, NEW.cash_in, NEW.cash_out, NEW.expected, NEW.carried,
            NEW.notes, NEW.coins, NEW.counted, NEW.explanation, NEW.submitted_by, NEW.submitted_at) THEN
        RAISE EXCEPTION 'A day closing cannot be changed' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER branch_day_closings_kept BEFORE UPDATE OR DELETE ON branch_day_closings
    FOR EACH ROW EXECUTE FUNCTION branch_day_closing_kept();

-- Nothing is added to a closed day.
CREATE FUNCTION branch_cash_day_open() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM branch_day_closings WHERE branch_id = NEW.branch_id AND status <> 'REOPENED' AND day >= NEW.day) THEN
        RAISE EXCEPTION 'The cash book of % is closed', NEW.day USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER branch_cash_entries_day_open BEFORE INSERT ON branch_cash_entries
    FOR EACH ROW EXECUTE FUNCTION branch_cash_day_open();
