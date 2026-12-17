INSERT INTO support_categories (id, parent_id, category, code, name, description, default_team, sort_order, created_at, updated_at)
VALUES (gen_random_uuid(), NULL, 'PRIVACY', 'PRIVACY', 'Privacy & personal data',
        'Seeing, correcting or deleting your data, withdrawing consent, and privacy complaints', NULL, 95, now(), now());

INSERT INTO support_categories (id, parent_id, category, code, name, default_priority, sort_order, created_at, updated_at)
SELECT gen_random_uuid(), p.id, 'PRIVACY', s.code, s.name, s.priority, s.sort_order, now(), now()
FROM (VALUES ('PRIVACY_ACCESS', 'See or correct my data', NULL, 1),
             ('PRIVACY_DELETION', 'Delete my data', NULL, 2),
             ('PRIVACY_CONSENT', 'Withdraw my consent', NULL, 3),
             ('PRIVACY_COMPLAINT', 'Privacy complaint', 'HIGH', 4)) AS s(code, name, priority, sort_order)
JOIN support_categories p ON p.code = 'PRIVACY';
