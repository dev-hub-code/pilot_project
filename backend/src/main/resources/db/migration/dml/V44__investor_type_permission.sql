-- Switching an investor between the online and network referral schemes.
INSERT INTO permissions (code, category, description, reserved, sensitive)
VALUES ('INVESTOR_TYPE_CHANGE', 'INVESTOR', 'Switch an investor between online and network', FALSE, TRUE)
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM (VALUES ('SUPER_ADMIN', 'INVESTOR_TYPE_CHANGE'),
             ('PLATFORM_ADMIN', 'INVESTOR_TYPE_CHANGE')) AS g(role_name, permission_code)
JOIN roles r ON r.name = g.role_name
JOIN permissions p ON p.code = g.permission_code
ON CONFLICT DO NOTHING;
