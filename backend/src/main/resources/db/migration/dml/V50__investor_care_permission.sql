INSERT INTO permissions (id, code, category, description, sensitive, reserved)
VALUES (gen_random_uuid(), 'INVESTOR_CARE', 'INVESTOR', 'Follow investors: overview, notes, follow-ups and maturities', TRUE, FALSE);

-- Relationship managers look after their branches' investors and work on their branches' leads.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM (VALUES
    ('SUPER_ADMIN', 'INVESTOR_CARE'),
    ('HO_OPERATIONS_MANAGER', 'INVESTOR_CARE'),
    ('BRANCH_MANAGER', 'INVESTOR_CARE'),
    ('BRANCH_RELATIONSHIP_MANAGER', 'INVESTOR_CARE LEAD_VIEW LEAD_CREATE LEAD_UPDATE')) AS g (role, codes)
    CROSS JOIN LATERAL unnest(string_to_array(g.codes, ' ')) AS c (code)
    JOIN roles r ON r.name = g.role
    JOIN permissions p ON p.code = c.code
ON CONFLICT DO NOTHING;
