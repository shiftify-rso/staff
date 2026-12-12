# `staff` — Service Spec

## Purpose
- **Tier:** generic (general SPEC §10)
- **Responsibility:** Directory for organizations, departments, positions, skills and employees. This slice implements creating an employee.

## Resolved open decisions
| ID | Choice | Why |
|---|---|---|
| O-db (employee create) | PostgreSQL, employee IDs are UUIDs. The employee and idempotency tables enforce RLS by organization. | Identity stays stable across services and the database enforces tenant isolation. |
| O-api (employee create) | Admin-only `POST /v1/employees`; the optional `Idempotency-Key` follows the BFF create input. | Supports both BFF and direct REST callers and makes keyed retries safe. |
| O-events (employee create) | Topic `staff.employee.v1`, one partition on kind, seven-day retention. UTF-8 employee UUID key, `type` header `employee.created`, JSON object value. | Orders messages by employee and gives consumers a stable key and `event_id` for retries. |

## Owned data
- `employees`: employee data and UUID keyed by organization. Normalized email is unique within an organization. The create endpoint accepts empty department and skill ID lists while the directories and their reference checks are pending.
- `employee_create_requests`: normalized request and response keyed by organization and idempotency key. A conflicting payload returns 409. Concurrent requests with the same key serialize at the unique key. The stored response lets a retry return the originally created employee.
- `outbox`: employee event and tenant ID. Event ID is the primary key and `created_at` is indexed for retention. The service writes all three records in one transaction. Each transaction sets `staff.org_id` from the JWT claim.

## API
- [OpenAPI contract](contracts/openapi.yaml).
- `POST /v1/employees` creates an employee in the token's organization. It requires an admin realm role from `realm_access.roles` and a non-blank `org_id` claim, and responds with 201.

## Events
| Direction | Event | Schema (Apicurio ID) | Notes |
|---|---|---|---|
| produces | `employee.created` | `default/staff.employee.created.v1` version `1`. [JSON Schema](contracts/events/employee.created.v1.schema.json) | Debezium EventRouter publishes the transaction's outbox row. Consumers deduplicate by `event_id`. |

The [AsyncAPI contract](contracts/asyncapi.yaml) describes the Kafka binding. The local schema registration enforces backward compatibility in Apicurio. Kafka values use plain JSON.

## Dependencies
| Needs | From | Mechanism (sync call / replica) | Protocol |
|---|---|---|---|
| Verify token signature and issuer | Keycloak | Local token verification with issuer and cached public keys | OIDC / JWT |
| Employee, idempotency and outbox storage | Staff PostgreSQL database | Transaction | JDBC |

## Failure behaviour
Opening a database transaction can fail with 503. A statement error rolls back the employee, its outbox event and the idempotency reservation. Readiness includes a database check. Token validation requires the expected issuer and access to a trusted signing key. Kafka is outside the create transaction. When Connect recovers, the outbox connector resumes from its stored position or snapshots retained outbox rows if the position is unavailable.

## Config & secrets
| Parameter | Purpose | Default | Source | Live reload |
|---|---|---|---|---|
| `STAFF_DB_URL` | Staff JDBC URL | `jdbc:postgresql://localhost:5432/staff` | env | Restart |
| `STAFF_DB_USER` | Non-superuser PostgreSQL role | `staff` | env or Secret | Restart |
| `STAFF_DB_PASSWORD` | PostgreSQL password | Empty | env or Secret | Restart |
| `STAFF_JWT_ISSUER_URI` | JWT issuer to validate | `http://localhost/auth/realms/shiftify-dev` | env | Restart |
| `STAFF_JWT_JWK_SET_URI` | Signing keys endpoint | Dev issuer + `/protocol/openid-connect/certs` | env | Restart |

Kind uses two gigabytes for the database and points both Envoy and Spring at the local realm. The Helm chart provisions the database, gateway route, Kafka topic, Debezium connector, and daily retention job. CNPG generates `staff-db-app`. Managed roles use `staff-db-debezium` and `staff-db-outbox-cleanup`. For production, provide those two secrets via the platform's secret management. The production values reserve four gigabytes and require an explicit public issuer and production image.

## Acceptance tests
The [integration test](src/test/java/org/shiftify/staff/employee/EmployeeCreateIntegrationTest.java) covers creation, admin and tenant checks, concurrent retries, duplicate emails, and rollback if writing the outbox fails. The [kind smoke script](scripts/smoke-kind.sh) checks a request through Envoy and the resulting employee event in Kafka. Provisioning the new employee's login (general SPEC §15) is covered by the `auth` consumer.
