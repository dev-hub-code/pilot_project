-- Two-step sign-in is optional for investors: they turn it on in their settings. An investor who cannot use their
-- authenticator turns it off with a code emailed to the account's address. Only a hash of each code is stored.
CREATE TABLE mfa_email_codes (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    code_hash character varying(64) NOT NULL,
    failed_attempts integer DEFAULT 0 NOT NULL,
    created_at timestamp with time zone NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    used_at timestamp with time zone,
    CONSTRAINT mfa_email_codes_pkey PRIMARY KEY (id),
    CONSTRAINT mfa_email_codes_user_fkey FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT mfa_email_codes_expiry_chk CHECK (expires_at > created_at),
    CONSTRAINT mfa_email_codes_attempts_chk CHECK (failed_attempts >= 0)
);

CREATE INDEX mfa_email_codes_user_idx ON mfa_email_codes (user_id);
