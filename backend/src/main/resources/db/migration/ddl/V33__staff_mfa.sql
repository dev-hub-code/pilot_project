-- Multi-factor sign-in with an authenticator app (TOTP, RFC 6238). Required for every staff account; an administrator
-- with USER_MFA_RESET can reset it for someone who lost their phone. users.mfa_enabled mirrors whether a row exists here.
CREATE TABLE user_mfa (
    user_id uuid NOT NULL,
    -- The shared secret, encrypted with the field-encryption keys (context "user_mfa.secret").
    secret_encrypted text NOT NULL,
    enrolled_at timestamp with time zone NOT NULL,
    -- The last 30-second time step a code was accepted for: a code is never accepted twice.
    last_used_step bigint,
    CONSTRAINT user_mfa_pkey PRIMARY KEY (user_id),
    CONSTRAINT user_mfa_user_fkey FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

-- One-time codes for signing in without the phone. Only a keyed fingerprint of each is stored.
CREATE TABLE mfa_recovery_codes (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    code_hash character varying(64) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    used_at timestamp with time zone,
    CONSTRAINT mfa_recovery_codes_pkey PRIMARY KEY (id),
    CONSTRAINT mfa_recovery_codes_user_fkey FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT mfa_recovery_codes_unique UNIQUE (user_id, code_hash)
);

-- The second step of a sign-in: issued once the password is right, exchanged for a session with a valid code. When the
-- account has no authenticator yet (a staff member's first sign-in, or after a reset), it carries the new secret.
CREATE TABLE mfa_challenges (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    token_hash character varying(64) NOT NULL,
    pending_secret_encrypted text,
    failed_attempts integer DEFAULT 0 NOT NULL,
    created_at timestamp with time zone NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    used_at timestamp with time zone,
    CONSTRAINT mfa_challenges_pkey PRIMARY KEY (id),
    CONSTRAINT mfa_challenges_user_fkey FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT mfa_challenges_token_unique UNIQUE (token_hash),
    CONSTRAINT mfa_challenges_attempts_chk CHECK (failed_attempts >= 0)
);

CREATE INDEX mfa_challenges_user_idx ON mfa_challenges (user_id);
