-- Writing a breach notice and emailing it to the people affected.
INSERT INTO permissions (code, category, description, reserved, sensitive)
VALUES ('BREACH_NOTICE_SEND', 'COMPLIANCE', 'Write breach notices and email them to everyone affected', FALSE, TRUE)
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM (VALUES ('SUPER_ADMIN', 'BREACH_NOTICE_SEND'),
             ('COMPLIANCE_MANAGER', 'BREACH_NOTICE_SEND')) AS g(role_name, permission_code)
JOIN roles r ON r.name = g.role_name
JOIN permissions p ON p.code = g.permission_code
ON CONFLICT DO NOTHING;
