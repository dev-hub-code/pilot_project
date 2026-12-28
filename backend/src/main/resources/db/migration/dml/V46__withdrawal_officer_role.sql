-- Reviews and approves withdrawals, and nothing else: FINANCE_APPROVER, which also may, can adjust the ledger too.
INSERT INTO roles (id, name, description, system, version, created_at, updated_at, department_id)
SELECT gen_random_uuid(), 'WITHDRAWAL_OFFICER', 'Withdrawal officer', FALSE, 0, now(), now(), department_id
FROM roles WHERE name = 'FINANCE_APPROVER'
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('WITHDRAWAL_VIEW', 'WITHDRAWAL_APPROVE', 'WITHDRAWAL_REJECT')
WHERE r.name = 'WITHDRAWAL_OFFICER'
ON CONFLICT DO NOTHING;
