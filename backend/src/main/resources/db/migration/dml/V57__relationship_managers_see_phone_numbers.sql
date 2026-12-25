-- They look after their branch's investors by phone.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.name = 'BRANCH_RELATIONSHIP_MANAGER' AND p.code = 'PHONE_NUMBER_VIEW'
ON CONFLICT DO NOTHING;
