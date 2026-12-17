-- The privacy notice (DPDP Act, 2023) and who agreed to it. No wording is shipped: sign-up asks for agreement, and the
-- site shows the notice, only once a super administrator has published the first version.
CREATE TABLE privacy_notice_versions (
    id uuid NOT NULL,
    version integer NOT NULL,
    title character varying(200) NOT NULL,
    body text NOT NULL,
    created_by uuid,
    created_at timestamp with time zone NOT NULL,
    CONSTRAINT privacy_notice_versions_pkey PRIMARY KEY (id),
    CONSTRAINT privacy_notice_versions_version_uk UNIQUE (version),
    CONSTRAINT privacy_notice_versions_created_by_fkey FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT privacy_notice_versions_body_chk CHECK (length(body) BETWEEN 1 AND 100000),
    CONSTRAINT privacy_notice_versions_version_chk CHECK (version > 0)
);

-- One row per version a person agreed to, kept as proof of consent.
CREATE TABLE privacy_consents (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    notice_version integer NOT NULL,
    source character varying(20) NOT NULL,
    agreed_at timestamp with time zone NOT NULL,
    CONSTRAINT privacy_consents_pkey PRIMARY KEY (id),
    CONSTRAINT privacy_consents_user_version_uk UNIQUE (user_id, notice_version),
    CONSTRAINT privacy_consents_user_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT privacy_consents_version_fkey FOREIGN KEY (notice_version) REFERENCES privacy_notice_versions (version),
    CONSTRAINT privacy_consents_source_chk CHECK (source IN ('SIGN_UP', 'INVITATION', 'SIGNED_IN'))
);
CREATE INDEX privacy_consents_version_idx ON privacy_consents (notice_version);

-- The version in force when someone sent the website's enquiry form; null before there was one.
ALTER TABLE leads ADD COLUMN privacy_notice_version integer;

-- Privacy requests and complaints are their own support category.
ALTER TABLE support_tickets DROP CONSTRAINT support_tickets_category_chk;
ALTER TABLE support_tickets ADD CONSTRAINT support_tickets_category_chk CHECK (category IN
    ('ACCOUNT', 'INVESTMENT', 'PAYMENT', 'EARNINGS', 'WITHDRAWAL', 'KYC', 'REFERRAL', 'TECHNICAL', 'PRIVACY', 'OTHER'));
ALTER TABLE support_categories DROP CONSTRAINT support_categories_category_chk;
ALTER TABLE support_categories ADD CONSTRAINT support_categories_category_chk CHECK (category IN
    ('ACCOUNT', 'INVESTMENT', 'PAYMENT', 'EARNINGS', 'WITHDRAWAL', 'KYC', 'REFERRAL', 'TECHNICAL', 'PRIVACY', 'OTHER'));
