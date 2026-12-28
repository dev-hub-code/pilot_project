-- Closing a branch's day becomes a permission of its own, so the Branch Finance Executive can do it when the Branch Manager
-- is away without keeping the rest of the branch's cash.
INSERT INTO permissions (id, code, category, description, sensitive, reserved)
VALUES (gen_random_uuid(), 'BRANCH_DAY_CLOSE', 'BRANCHES', 'Count the cash and close the day at one''s own branch', TRUE, FALSE);

INSERT INTO role_permissions (role_id, permission_id)
SELECT DISTINCT rp.role_id, p.id
FROM role_permissions rp
         JOIN permissions held ON held.id = rp.permission_id AND held.code = 'BRANCH_CASH_MANAGE'
         CROSS JOIN permissions p
WHERE p.code = 'BRANCH_DAY_CLOSE'
UNION
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE p.code = 'BRANCH_DAY_CLOSE' AND r.name = 'BRANCH_FINANCE_EXECUTIVE'
ON CONFLICT DO NOTHING;
