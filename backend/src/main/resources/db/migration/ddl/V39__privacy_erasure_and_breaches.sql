-- Erasing personal data once it has been kept long enough, and telling people about a breach of their data.

-- ------------------------------------------------------------------------------------------- closed accounts
-- Accounts closed at their owner's request. Their data is erased in two steps: the profile first, then the records
-- the law has us keep for longer (identity documents, bank details, invoices, agreements).
CREATE TABLE privacy_closures (
    user_id uuid NOT NULL,
    closed_at timestamp with time zone NOT NULL,
    profile_erased_at timestamp with time zone,
    records_erased_at timestamp with time zone,
    CONSTRAINT privacy_closures_pkey PRIMARY KEY (user_id),
    CONSTRAINT privacy_closures_user_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT privacy_closures_order_chk CHECK (records_erased_at IS NULL OR profile_erased_at IS NOT NULL)
);

-- ------------------------------------------------------------------------------------------- append-only tables
-- These stay append-only, with one exception: a transaction of the erasure job, which switches on
-- sealease.privacy_erasure for itself, may blank the columns named in the trigger (personal data only: never an
-- amount, a date or a reference), or delete the row where the trigger says DELETE.
CREATE FUNCTION forbid_mutation_except_erasure() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF current_setting('sealease.privacy_erasure', true) = 'on' THEN
        IF TG_OP = 'DELETE' AND TG_ARGV[0] = 'DELETE' THEN
            RETURN OLD;
        END IF;
        IF TG_OP = 'UPDATE' AND TG_ARGV[0] <> 'DELETE'
           AND to_jsonb(NEW) - TG_ARGV::text[] = to_jsonb(OLD) - TG_ARGV::text[] THEN
            RETURN NEW;
        END IF;
    END IF;
    RAISE EXCEPTION 'Table % is append-only: % is not permitted', TG_TABLE_NAME, TG_OP
        USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

DROP TRIGGER invoices_immutable ON invoices;
CREATE TRIGGER invoices_immutable BEFORE DELETE OR UPDATE ON invoices FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('buyer_name', 'buyer_email', 'buyer_address');
DROP TRIGGER lease_agreements_immutable ON lease_agreements;
CREATE TRIGGER lease_agreements_immutable BEFORE DELETE OR UPDATE ON lease_agreements FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('body');
DROP TRIGGER lease_agreement_acceptances_immutable ON lease_agreement_acceptances;
CREATE TRIGGER lease_agreement_acceptances_immutable BEFORE DELETE OR UPDATE ON lease_agreement_acceptances FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('ip_address', 'user_agent', 'body');
DROP TRIGGER withdrawal_notes_immutable ON withdrawal_notes;
CREATE TRIGGER withdrawal_notes_immutable BEFORE DELETE OR UPDATE ON withdrawal_notes FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('body');
DROP TRIGGER withdrawal_events_immutable ON withdrawal_events;
CREATE TRIGGER withdrawal_events_immutable BEFORE DELETE OR UPDATE ON withdrawal_events FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('reason');
DROP TRIGGER ticket_messages_immutable ON ticket_messages;
CREATE TRIGGER ticket_messages_immutable BEFORE DELETE OR UPDATE ON ticket_messages FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('body');
DROP TRIGGER support_feedback_immutable ON support_feedback;
CREATE TRIGGER support_feedback_immutable BEFORE DELETE OR UPDATE ON support_feedback FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('comment');
DROP TRIGGER support_escalations_immutable ON support_escalations;
CREATE TRIGGER support_escalations_immutable BEFORE DELETE OR UPDATE ON support_escalations FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('reason');
DROP TRIGGER ticket_attachments_immutable ON ticket_attachments;
CREATE TRIGGER ticket_attachments_immutable BEFORE DELETE OR UPDATE ON ticket_attachments FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('DELETE');
DROP TRIGGER lead_activities_immutable ON lead_activities;
CREATE TRIGGER lead_activities_immutable BEFORE DELETE OR UPDATE ON lead_activities FOR EACH ROW
    EXECUTE FUNCTION forbid_mutation_except_erasure('DELETE');

-- The audit log: as before (V32), and the erasure job may take out a person's email address, network address and
-- browser. What was done, by which account and when, always stays.
CREATE OR REPLACE FUNCTION audit_logs_guard() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF TG_OP = 'DELETE'
       AND current_setting('sealease.audit_retention', true) = 'on'
       AND OLD.action IN ('LOGIN', 'LOGIN_FAILED', 'LOGOUT', 'LOGOUT_ALL', 'ACCOUNT_LOCKED',
                          'TOKEN_REFRESH_REUSE_DETECTED', 'PASSWORD_RESET_REQUESTED', 'PASSWORD_RESET',
                          'PASSWORD_CHANGE', 'EMAIL_VERIFIED', 'EMAIL_VERIFICATION_SENT') THEN
        RETURN OLD;
    END IF;
    IF TG_OP = 'UPDATE'
       AND current_setting('sealease.privacy_erasure', true) = 'on'
       AND to_jsonb(NEW) - '{new_value,ip_address,user_agent}'::text[] = to_jsonb(OLD) - '{new_value,ip_address,user_agent}'::text[]
       AND (NEW.new_value IS NOT DISTINCT FROM OLD.new_value OR NEW.new_value = OLD.new_value - 'email')
       AND (NEW.ip_address IS NULL OR NEW.ip_address = OLD.ip_address)
       AND (NEW.user_agent IS NULL OR NEW.user_agent = OLD.user_agent) THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'Table % is append-only: % is not permitted', TG_TABLE_NAME, TG_OP
        USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

-- ------------------------------------------------------------------------------------------- breaches
-- A notice to the people a breach affects (DPDP Rules, 2025, rule 7): the five things it has to tell them.
CREATE TABLE privacy_breaches (
    id uuid NOT NULL,
    title character varying(150) NOT NULL,
    discovered_at timestamp with time zone NOT NULL,
    what_happened character varying(4000) NOT NULL,
    consequences character varying(4000) NOT NULL,
    our_measures character varying(4000) NOT NULL,
    your_steps character varying(4000) NOT NULL,
    contact character varying(500) NOT NULL,
    audience character varying(20) NOT NULL,
    -- For CHOSEN while a draft: their email addresses, one a line. Cleared once sent (see the recipients).
    chosen_emails text,
    status character varying(10) NOT NULL,
    created_by uuid NOT NULL,
    created_at timestamp with time zone NOT NULL,
    sent_by uuid,
    sent_at timestamp with time zone,
    CONSTRAINT privacy_breaches_pkey PRIMARY KEY (id),
    CONSTRAINT privacy_breaches_created_by_fkey FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT privacy_breaches_sent_by_fkey FOREIGN KEY (sent_by) REFERENCES users (id),
    CONSTRAINT privacy_breaches_audience_chk CHECK (audience IN ('EVERYONE', 'ACCOUNTS', 'CHOSEN')),
    CONSTRAINT privacy_breaches_status_chk CHECK (status IN ('DRAFT', 'SENT')),
    CONSTRAINT privacy_breaches_sent_chk CHECK ((status = 'SENT') = (sent_at IS NOT NULL) AND (sent_at IS NULL) = (sent_by IS NULL))
);

CREATE TABLE privacy_breach_recipients (
    id uuid NOT NULL,
    breach_id uuid NOT NULL,
    user_id uuid,
    email character varying(254) NOT NULL,
    first_name character varying(100),
    status character varying(10) NOT NULL,
    attempts smallint NOT NULL DEFAULT 0,
    next_attempt_at timestamp with time zone NOT NULL,
    sent_at timestamp with time zone,
    CONSTRAINT privacy_breach_recipients_pkey PRIMARY KEY (id),
    CONSTRAINT privacy_breach_recipients_uk UNIQUE (breach_id, email),
    CONSTRAINT privacy_breach_recipients_breach_fkey FOREIGN KEY (breach_id) REFERENCES privacy_breaches (id),
    CONSTRAINT privacy_breach_recipients_user_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT privacy_breach_recipients_status_chk CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);
CREATE INDEX privacy_breach_recipients_pending_idx ON privacy_breach_recipients (next_attempt_at) WHERE status = 'PENDING';
