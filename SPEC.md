# `staff` — Service Spec

## Purpose
- **Tier:** generic (general SPEC §10)
- **Responsibility:** Directory of organizations, departments, positions, skills and employees. Phase 1 (walking skeleton): create, list and read employees, and publish `employee.created`.

## Resolved open decisions
| ID | Choice | Why |
|---|---|---|
| O-db (employees) | Database `staff` on the shared server `services-db`, from infra's `charts/service-db`. `org_id` is a uuid; row-level security on every tenant table, keyed by `app.org_id`. Employee ids are random uuids. Department and skill ids are `uuid[]` columns until those directories exist | The template gives in-cluster passwords and database isolation (R3); RLS keeps a forgotten filter from leaking another organization's rows (R10) |
| O-api (employees) | `POST /v1/employees` for admins, with an optional `Idempotency-Key`. `GET /v1/employees` (cursor pages ordered by name, then id) and `GET /v1/employees/{id}` for admins and managers. Errors carry `field` (the API's snake_case name) and `code` | Matches what bff needs for `employees`, `employee(id)` and `createEmployee`; bff maps field names to its GraphQL input |
| O-events (employees) | Topic `staff.employee.v1`, one partition, 7 days retention. Key: employee id as a UTF-8 string. Header `type` = `employee.created`. JSON value with the full employee, `event_id` and `occurred_at` | One key per employee keeps its events in order. The full employee lets `rules`, `swap` and others build replicas without calling staff; adding required fields later would break schema compatibility |

## Owned data
- `employees`: `id` (primary key), `org_id`, `name`, `email`, `role`, `seniority`, `contract_hours_per_week` (> 0, ≤ 80), `department_ids`, `skill_ids`. Email is trimmed, lowercased and unique per organization. Index on `(org_id, lower(name), id)` for the ordered list.
- `employee_create_requests`: `(org_id, idempotency_key)` → the normalized request and the employee it created. A concurrent retry waits on the key and then returns the same employee; the same key with another employee is a 409.
- `outbox`: as in the template (no RLS). The employee, its idempotency row and its outbox row are written in one transaction.

Every transaction sets `app.org_id` from the token before touching a tenant table. Without it, queries see no rows.

## API
- Contract: [`contracts/openapi.yaml`](contracts/openapi.yaml), with every error code.

| Method | Path | Roles | Purpose |
|---|---|---|---|
| `POST` | `/v1/employees` | admin | Create an employee; 201 with the employee |
| `GET` | `/v1/employees?limit=&cursor=` | admin, manager | One page (`limit` 1–100, default 50) as `{items: [{cursor, employee}], has_more}` |
| `GET` | `/v1/employees/{id}` | admin, manager | One employee; 404 when it isn't in the caller's organization |

Every call needs a token whose `org_id` claim is a uuid (403 `ORGANIZATION_REQUIRED` otherwise). The cursor is opaque to clients.

## Events
| Direction | Event | Schema (Apicurio ID) | Notes |
|---|---|---|---|
| produces | `employee.created` | `default/staff.employee.created.v1`. [JSON Schema](contracts/events/employee.created.v1.schema.json) | Debezium's outbox event router publishes the committed outbox row. At least once: consumers deduplicate by `event_id`. [AsyncAPI](contracts/asyncapi.yaml) |

## Dependencies
| Needs | From | Mechanism (sync call / replica) | Protocol |
|---|---|---|---|
| Token signature and issuer | Keycloak | Cached signing keys (JWKS) | OIDC / JWT |
| Employee, idempotency and outbox storage | `services-db`, database `staff` | Transaction | JDBC |
| Publishing events | Kafka Connect (Debezium) | Reads the outbox through logical replication | Kafka |

## Failure behaviour
- **Database down:** requests fail fast with 503 (`CannotCreateTransactionException`), and readiness turns false, so the gateway stops sending traffic. No retries inside staff; a create retried with the same `Idempotency-Key` is safe.
- **Kafka or Connect down:** creates still succeed; the events wait in the outbox. When Connect is back it continues from its replication slot, or re-reads the last 7 days of outbox rows if the slot was lost (infra README → Lost replication slot). Consumers see duplicates, never gaps.
- **Keycloak down:** tokens keep validating with the cached keys; new signing keys can't be fetched.
- **A failed write** (for example the outbox insert) rolls back the employee and the idempotency row together.

## Config & secrets
Listed in the [README](README.md#configuration). Secret: `staff-db-app` (generated in the cluster by the chart's password Job). Dev and prod differ in the image, the issuer and the replicas (`chart/values-dev.yaml`, `chart/values-prod.yaml`).

## Acceptance tests
- General SPEC §15 (Staff: an admin creates an employee and the employee gets a login): staff stores the employee and emits `employee.created`; `auth` creates the login.
- `./gradlew test` starts PostgreSQL with Testcontainers and calls staff over HTTP as the non-superuser owner: create with event payload, idempotent and concurrent retries, per-organization email uniqueness, validation codes and fields, roles and `org_id`, rollback when the outbox write fails, the RLS and Debezium grants, paging and tenant isolation of the reads.
- [`scripts/smoke-kind.sh`](scripts/smoke-kind.sh) on kind: create through Envoy, retry with the same key, read it back by id and in the list, and find the `employee.created` record on Kafka with its key, header and fields.

## TODO
- Metrics and tracing (OTel, Prometheus), live reload of a ConfigMap (Spring Cloud Kubernetes), CI workflow.
- Retention for `employee_create_requests`.
- Departments, positions, skills; employee updates and `employee.updated`.
