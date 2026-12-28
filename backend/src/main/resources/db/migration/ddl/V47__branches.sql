-- One company: a Head Office and its branches. Branches are deactivated, never deleted: people and money stay linked.
CREATE TABLE branches (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    code character varying(20) NOT NULL,
    name character varying(100) NOT NULL,
    address character varying(500) NOT NULL,
    city character varying(100),
    district character varying(100),
    state character varying(100),
    contact_phone character varying(20),
    opened_on date,
    head_office boolean DEFAULT false NOT NULL,
    active boolean DEFAULT true NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    created_by uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT branches_pkey PRIMARY KEY (id),
    CONSTRAINT branches_created_by_fkey FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT branches_code_chk CHECK (code ~ '^[A-Z0-9][A-Z0-9-]{1,19}$'),
    CONSTRAINT branches_head_office_active_chk CHECK (active OR NOT head_office)
);
CREATE UNIQUE INDEX branches_name_uk ON branches (lower(name));
CREATE UNIQUE INDEX branches_code_uk ON branches (code);
CREATE UNIQUE INDEX branches_head_office_uk ON branches (head_office) WHERE head_office;

-- The address the app already gives investors; FlywayPlaceholders fills it in, escaped for these quotes.
INSERT INTO branches (code, name, address, head_office)
VALUES ('HO', 'Head Office', left(coalesce(nullif('${office-address}', ''), 'Address not set yet'), 500), true);

-- Branch employees work at one or several. Head Office employees have no row: they see every branch.
CREATE TABLE staff_branches (
    user_id uuid NOT NULL,
    branch_id uuid NOT NULL,
    assigned_by uuid NOT NULL,
    assigned_at timestamp with time zone NOT NULL,
    CONSTRAINT staff_branches_pkey PRIMARY KEY (user_id, branch_id),
    CONSTRAINT staff_branches_user_id_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT staff_branches_branch_id_fkey FOREIGN KEY (branch_id) REFERENCES branches (id),
    CONSTRAINT staff_branches_assigned_by_fkey FOREIGN KEY (assigned_by) REFERENCES users (id)
);
CREATE INDEX staff_branches_branch_id_idx ON staff_branches (branch_id);

-- Who each employee reports to.
CREATE TABLE staff_managers (
    user_id uuid NOT NULL,
    manager_id uuid NOT NULL,
    assigned_by uuid NOT NULL,
    assigned_at timestamp with time zone NOT NULL,
    CONSTRAINT staff_managers_pkey PRIMARY KEY (user_id),
    CONSTRAINT staff_managers_user_id_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT staff_managers_manager_id_fkey FOREIGN KEY (manager_id) REFERENCES users (id),
    CONSTRAINT staff_managers_assigned_by_fkey FOREIGN KEY (assigned_by) REFERENCES users (id),
    CONSTRAINT staff_managers_not_self_chk CHECK (user_id <> manager_id)
);

-- Each investor's branch over time; the open row (no to_at) is where they belong now.
CREATE TABLE investor_branches (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    branch_id uuid NOT NULL,
    from_at timestamp with time zone NOT NULL,
    to_at timestamp with time zone,
    assigned_by uuid,
    reason character varying(500),
    CONSTRAINT investor_branches_pkey PRIMARY KEY (id),
    CONSTRAINT investor_branches_user_id_fkey FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT investor_branches_branch_id_fkey FOREIGN KEY (branch_id) REFERENCES branches (id),
    CONSTRAINT investor_branches_assigned_by_fkey FOREIGN KEY (assigned_by) REFERENCES users (id),
    CONSTRAINT investor_branches_period_chk CHECK (to_at IS NULL OR to_at >= from_at)
);
CREATE UNIQUE INDEX investor_branches_current_uk ON investor_branches (user_id) WHERE to_at IS NULL;
CREATE INDEX investor_branches_branch_idx ON investor_branches (branch_id) WHERE to_at IS NULL;
CREATE INDEX investor_branches_history_idx ON investor_branches (user_id, from_at);

-- Network investors who joined before there were branches belong to Head Office until they are moved.
INSERT INTO investor_branches (user_id, branch_id, from_at)
SELECT n.user_id, b.id, now() FROM network_investors n CROSS JOIN branches b WHERE b.head_office;

-- The branch an invited client will belong to; null means Head Office.
ALTER TABLE investor_invitations ADD COLUMN branch_id uuid,
    ADD CONSTRAINT investor_invitations_branch_id_fkey FOREIGN KEY (branch_id) REFERENCES branches (id);

-- branch_role: its holders see only their own branches. retired: replaced by a newer role; nobody new is given it.
ALTER TABLE roles ADD COLUMN branch_role boolean DEFAULT false NOT NULL,
    ADD COLUMN retired boolean DEFAULT false NOT NULL;
