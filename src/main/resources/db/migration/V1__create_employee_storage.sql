-- Based on infra's charts/service-db/files/V1__init.sql. Runs as the owner user staff.

-- Only staff and its Debezium user may connect to this database on the shared server.
REVOKE CONNECT ON DATABASE staff FROM PUBLIC;
GRANT CONNECT ON DATABASE staff TO staff_debezium;

-- Transactional outbox, read by Debezium. No row-level security: Debezium's re-read and the cleanup job
-- would see no rows.
CREATE TABLE outbox (
  id            uuid PRIMARY KEY,
  aggregatetype text NOT NULL,
  aggregateid   text NOT NULL,
  type          text NOT NULL,
  payload       jsonb NOT NULL,
  created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX outbox_created_at ON outbox (created_at);
GRANT SELECT ON outbox TO staff_debezium;

CREATE TABLE employees (
  id                      uuid PRIMARY KEY,
  org_id                  uuid NOT NULL,
  name                    text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 200),
  email                   text NOT NULL CHECK (char_length(email) BETWEEN 3 AND 254),
  role                    text NOT NULL CHECK (role IN ('admin', 'manager', 'employee')),
  seniority               text NOT NULL CHECK (seniority IN ('intern', 'junior', 'mid', 'senior')),
  contract_hours_per_week numeric NOT NULL CHECK (contract_hours_per_week > 0 AND contract_hours_per_week <= 80),
  department_ids          uuid[] NOT NULL DEFAULT '{}',
  skill_ids               uuid[] NOT NULL DEFAULT '{}',
  UNIQUE (org_id, email)
);
CREATE INDEX employees_by_name ON employees (org_id, lower(name), id);

-- Retries of a create with the same Idempotency-Key return the employee it created.
CREATE TABLE employee_create_requests (
  org_id          uuid NOT NULL,
  idempotency_key text NOT NULL,
  request         jsonb NOT NULL,
  employee_id     uuid,
  created_at      timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (org_id, idempotency_key)
);

ALTER TABLE employees ENABLE ROW LEVEL SECURITY;
ALTER TABLE employees FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant ON employees
  USING (org_id = nullif(current_setting('app.org_id', true), '')::uuid);

ALTER TABLE employee_create_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_create_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant ON employee_create_requests
  USING (org_id = nullif(current_setting('app.org_id', true), '')::uuid);
