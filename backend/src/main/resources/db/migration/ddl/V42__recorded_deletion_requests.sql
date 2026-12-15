-- Deletion requests that reached us outside the app, recorded by staff. Null for those made in the app.
ALTER TABLE privacy_requests
    ADD COLUMN recorded_by uuid,
    ADD COLUMN channel character varying(20),
    -- How staff made sure the person asking was the account's owner; only staff see it.
    ADD COLUMN recorded_note character varying(1000),
    ADD CONSTRAINT privacy_requests_recorded_by_fkey FOREIGN KEY (recorded_by) REFERENCES users (id),
    ADD CONSTRAINT privacy_requests_channel_chk CHECK (channel IN ('EMAIL', 'PHONE', 'LETTER', 'IN_PERSON')),
    ADD CONSTRAINT privacy_requests_recorded_chk CHECK ((recorded_by IS NULL) = (channel IS NULL));
