-- Resetting another account's multi-factor sign-in (for someone who lost their phone and recovery codes).
INSERT INTO permissions (code, category, description, reserved, sensitive)
VALUES ('USER_MFA_RESET', 'SECURITY', 'Reset multi-factor sign-in', FALSE, TRUE)
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM (VALUES ('SUPER_ADMIN', 'USER_MFA_RESET'),
             ('PLATFORM_ADMIN', 'USER_MFA_RESET'),
             ('SECURITY_ADMIN', 'USER_MFA_RESET')) AS g(role_name, permission_code)
JOIN roles r ON r.name = g.role_name
JOIN permissions p ON p.code = g.permission_code
ON CONFLICT DO NOTHING;
