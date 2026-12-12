CREATE TABLE employees (
    org_id text NOT NULL,
    id uuid NOT NULL,
    name text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 200),
    email text NOT NULL,
    role text NOT NULL CHECK (role IN ('admin', 'manager', 'employee')),
    seniority text NOT NULL CHECK (seniority IN ('intern', 'junior', 'mid', 'senior')),
    contract_hours_per_week numeric NOT NULL CHECK (contract_hours_per_week > 0 AND contract_hours_per_week <= 80),
    department_ids jsonb NOT NULL CHECK (jsonb_typeof(department_ids) = 'array'),
    skill_ids jsonb NOT NULL CHECK (jsonb_typeof(skill_ids) = 'array'),
    PRIMARY KEY (org_id, id),
    UNIQUE (org_id, email)
);

CREATE TABLE employee_create_requests (
    org_id text NOT NULL,
    idempotency_key text NOT NULL,
    request jsonb NOT NULL,
    response jsonb,
    PRIMARY KEY (org_id, idempotency_key)
);

CREATE TABLE outbox (
    id uuid PRIMARY KEY,
    org_id text NOT NULL,
    aggregatetype text NOT NULL,
    aggregateid text NOT NULL,
    type text NOT NULL,
    payload jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX outbox_created_at ON outbox (created_at);

ALTER TABLE employees ENABLE ROW LEVEL SECURITY;
ALTER TABLE employees FORCE ROW LEVEL SECURITY;
CREATE POLICY employees_tenant ON employees
    USING (org_id = current_setting('staff.org_id', true));

ALTER TABLE employee_create_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_create_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY employee_create_requests_tenant ON employee_create_requests
    USING (org_id = current_setting('staff.org_id', true));

ALTER TABLE outbox ENABLE ROW LEVEL SECURITY;
ALTER TABLE outbox FORCE ROW LEVEL SECURITY;
CREATE POLICY outbox_tenant ON outbox
    USING (org_id = current_setting('staff.org_id', true));

-- A standalone database can run the service without the CDC account.
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'debezium') THEN
        GRANT SELECT ON outbox TO debezium;
        CREATE POLICY outbox_debezium_snapshot ON outbox FOR SELECT TO debezium USING (true);
    END IF;
END
$$;
