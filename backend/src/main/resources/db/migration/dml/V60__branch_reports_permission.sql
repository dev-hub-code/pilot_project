-- Branch employees open the reports that are limited to their own branches; the others stay with Head Office.
INSERT INTO permissions (id, code, category, description, sensitive, reserved)
VALUES (gen_random_uuid(), 'BRANCH_REPORT_VIEW', 'BRANCHES', 'See the reports of the branches one works at', FALSE, FALSE);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE p.code = 'BRANCH_REPORT_VIEW'
  AND r.name IN ('SUPER_ADMIN', 'BRANCH_MANAGER', 'BRANCH_FINANCE_EXECUTIVE', 'BRANCH_RELATIONSHIP_MANAGER')
ON CONFLICT DO NOTHING;
