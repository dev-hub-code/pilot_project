INSERT INTO permissions (id, code, category, description, sensitive, reserved)
VALUES (gen_random_uuid(), 'WITHDRAWAL_REVIEW', 'FINANCE', 'Review withdrawals and forward them for approval', TRUE, FALSE);

-- Withdrawal Executives review; Finance Managers only approve. Every other role that approves until now also reviewed,
-- so it keeps doing both (never both on the same withdrawal).
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code = 'WITHDRAWAL_REVIEW'
WHERE r.name = 'HO_WITHDRAWAL_EXECUTIVE'
   OR (r.name <> 'HO_FINANCE_MANAGER'
       AND EXISTS (SELECT 1 FROM role_permissions rp JOIN permissions a ON a.id = rp.permission_id
                   WHERE rp.role_id = r.id AND a.code = 'WITHDRAWAL_APPROVE'))
ON CONFLICT DO NOTHING;
