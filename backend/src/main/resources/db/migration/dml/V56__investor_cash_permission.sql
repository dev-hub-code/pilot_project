INSERT INTO permissions (id, code, category, description, sensitive, reserved)
VALUES (gen_random_uuid(), 'BRANCH_CASH_DESK', 'BRANCHES', 'Receive investors'' cash and pay approved cash at their own branch', TRUE, FALSE);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE p.code = 'BRANCH_CASH_DESK' AND r.name IN ('SUPER_ADMIN', 'HO_FINANCE_EXECUTIVE', 'BRANCH_FINANCE_EXECUTIVE')
ON CONFLICT DO NOTHING;
