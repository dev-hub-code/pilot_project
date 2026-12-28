INSERT INTO permissions (id, code, category, description, sensitive, reserved)
VALUES (gen_random_uuid(), 'BRANCH_DAY_REVIEW', 'BRANCHES', 'Accept branches'' daily closings when the cash agrees', TRUE, FALSE);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE p.code = 'BRANCH_DAY_REVIEW' AND r.name IN ('SUPER_ADMIN', 'HO_FINANCE_MANAGER', 'HO_ACCOUNTS_EXECUTIVE')
ON CONFLICT DO NOTHING;
