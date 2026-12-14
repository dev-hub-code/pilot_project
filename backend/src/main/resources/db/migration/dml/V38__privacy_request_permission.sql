-- Answering people's privacy requests, which includes correcting a name, date of birth or nationality.
INSERT INTO permissions (code, category, description, reserved, sensitive)
VALUES ('PRIVACY_REQUEST_MANAGE', 'COMPLIANCE', 'Answer requests about personal data, and correct fixed details', FALSE, TRUE)
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM (VALUES ('SUPER_ADMIN', 'PRIVACY_REQUEST_MANAGE'),
             ('PLATFORM_ADMIN', 'PRIVACY_REQUEST_MANAGE'),
             ('COMPLIANCE_MANAGER', 'PRIVACY_REQUEST_MANAGE')) AS g(role_name, permission_code)
JOIN roles r ON r.name = g.role_name
JOIN permissions p ON p.code = g.permission_code
ON CONFLICT DO NOTHING;
