-- A refund is asked for on the order's page: the finance jobs that may ask for one open orders too.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE p.code = 'ORDER_VIEW' AND r.name IN ('HO_ACCOUNTS_EXECUTIVE', 'HO_FINANCE_MANAGER')
ON CONFLICT DO NOTHING;
