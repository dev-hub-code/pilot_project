-- People's rights over their data (DPDP Act, 2023, sections 6 and 11 to 14): requests to staff, each with the date it
-- must be answered by; someone to use the rights for them (nominee); and consent they withdrew.
CREATE TABLE privacy_requests (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    request_type character varying(20) NOT NULL,
    status character varying(20) NOT NULL,
    details character varying(2000),
    -- For a correction: the right values, null where nothing is wrong. Cleared once the request is closed.
    first_name character varying(100),
    last_name character varying(100),
    date_of_birth date,
    nationality character varying(2),
    created_at timestamp with time zone NOT NULL,
    due_at timestamp with time zone NOT NULL,
    closed_at timestamp with time zone,
    closed_by uuid,
    response character varying(2000),
    CONSTRAINT privacy_requests_pkey PRIMARY KEY (id),
    CONSTRAINT privacy_requests_user_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT privacy_requests_closed_by_fkey FOREIGN KEY (closed_by) REFERENCES users (id),
    CONSTRAINT privacy_requests_type_chk CHECK (request_type IN ('CORRECTION', 'DELETION', 'CONSENT_WITHDRAWAL', 'COMPLAINT')),
    CONSTRAINT privacy_requests_status_chk CHECK (status IN ('OPEN', 'COMPLETED', 'DECLINED', 'CANCELLED')),
    CONSTRAINT privacy_requests_closed_chk CHECK ((status = 'OPEN') = (closed_at IS NULL))
);
-- One open request of each kind at a time.
CREATE UNIQUE INDEX privacy_requests_open_uk ON privacy_requests (user_id, request_type) WHERE status = 'OPEN';
CREATE INDEX privacy_requests_due_idx ON privacy_requests (status, due_at);

CREATE TABLE privacy_nominees (
    user_id uuid NOT NULL,
    name character varying(200) NOT NULL,
    relationship character varying(100) NOT NULL,
    phone character varying(30),
    email character varying(254),
    updated_at timestamp with time zone NOT NULL,
    CONSTRAINT privacy_nominees_pkey PRIMARY KEY (user_id),
    CONSTRAINT privacy_nominees_user_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT privacy_nominees_contact_chk CHECK (phone IS NOT NULL OR email IS NOT NULL)
);

ALTER TABLE privacy_consents ADD COLUMN withdrawn_at timestamp with time zone;
