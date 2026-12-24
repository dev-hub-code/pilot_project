INSERT INTO permissions (id, code, category, description, sensitive, reserved)
VALUES (gen_random_uuid(), 'BRANCH_CASH_VIEW', 'BRANCHES', 'See branch cash books and cash movements', TRUE, FALSE),
       (gen_random_uuid(), 'BRANCH_CASH_MANAGE', 'BRANCHES', 'Keep their own branch''s cash: ask, send, count, deposit, spend', TRUE, FALSE),
       (gen_random_uuid(), 'BRANCH_CASH_APPROVE', 'BRANCHES', 'Approve cash movements, settle differences and set cash limits', TRUE, FALSE),
       (gen_random_uuid(), 'BRANCH_DEPOSIT_CONFIRM', 'BRANCHES', 'Confirm that branches'' cash deposits reached the bank', TRUE, FALSE);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM (VALUES
    ('SUPER_ADMIN', 'BRANCH_CASH_VIEW BRANCH_CASH_MANAGE BRANCH_CASH_APPROVE BRANCH_DEPOSIT_CONFIRM'),
    ('HO_FINANCE_MANAGER', 'BRANCH_CASH_VIEW BRANCH_CASH_APPROVE'),
    ('HO_FINANCE_EXECUTIVE', 'BRANCH_CASH_VIEW BRANCH_CASH_MANAGE'),
    ('HO_ACCOUNTS_EXECUTIVE', 'BRANCH_CASH_VIEW BRANCH_DEPOSIT_CONFIRM'),
    ('HO_OPERATIONS_MANAGER', 'BRANCH_CASH_VIEW'),
    ('HO_AUDITOR', 'BRANCH_CASH_VIEW'),
    ('BRANCH_MANAGER', 'BRANCH_CASH_VIEW BRANCH_CASH_MANAGE'),
    ('BRANCH_FINANCE_EXECUTIVE', 'BRANCH_CASH_VIEW')) AS g (role, codes)
    CROSS JOIN LATERAL unnest(string_to_array(g.codes, ' ')) AS c (code)
    JOIN roles r ON r.name = g.role
    JOIN permissions p ON p.code = c.code
ON CONFLICT DO NOTHING;
