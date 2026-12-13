# staff

People directory: departments, positions, skills and employees.

Part of [Shiftify](https://github.com/shiftify-rso/shiftify). See the [general spec](https://github.com/shiftify-rso/shiftify/blob/main/docs/SPEC.md).

| | |
|---|---|
| Tier | generic |
| Owns | Department, Position, Skill, Employee |
| Spec | [SPEC.md](SPEC.md) |

## What it does
Phase 1: employees. `POST /v1/employees` (admin) stores an employee and its `employee.created` event in one transaction; Debezium publishes the event to Kafka topic `staff.employee.v1`. `GET /v1/employees` and `GET /v1/employees/{id}` (admin, manager) read them. The organization comes from the token's `org_id` claim, and row-level security limits every query to it. Contracts: [OpenAPI](contracts/openapi.yaml), [AsyncAPI](contracts/asyncapi.yaml), [event schema](contracts/events/employee.created.v1.schema.json).

Stack: Java 25, Spring Boot 4, Spring MVC, JDBC (`JdbcClient`), Flyway, Spring Security (resource server).

Code layout, per feature (`employee/`), meant to be copied by other services:

| Package | Holds | May use |
|---|---|---|
| `api` | controller, request/response DTOs, problem+json mapping, the token's organization | `application`, `domain` |
| `application` | use cases (`EmployeeService`), transactions, ports for storage and the outbox | `domain` |
| `domain` | `Employee`, `NewEmployee` and their rules, domain errors | nothing else |
| `persistence` | JDBC adapters for the ports, row-level security per transaction | `application`, `domain` |

## Run and test
Needs Docker for the tests. Gradle downloads JDK 25 if it isn't installed.

```sh
./gradlew test       # PostgreSQL in a container (Testcontainers); staff over HTTP
./gradlew bootRun    # http://localhost:8080; needs a PostgreSQL database, see Configuration
```

For `bootRun`, the database user must own the `staff` database and must not be a superuser (or RLS is skipped). A role `staff_debezium` must exist, because the migration grants it access.

## Local Kubernetes
From `infra`: `make up PROFILE=all SERVICES=staff` (or with `auth bff web` for the walking skeleton). Tilt builds the JAR, packages it into an image and deploys [the chart](chart). The chart includes infra's [service database template](https://github.com/shiftify-rso/infra#service-database): the password Job, the users and database on `services-db`, the Debezium connector with the outbox event router, and the daily outbox cleanup. Tilt also registers the event schema in Apicurio.

The gateway routes `http://localhost/api/staff/v1/…` to staff and checks the JWT. Smoke test on a running cluster:

```sh
bash scripts/smoke-kind.sh
```

It creates a test employee as `admin`, retries with the same key, reads it back, and checks the `employee.created` record on Kafka. The test employees stay in the dev database.

## Configuration
| Parameter | Purpose | Default | Source |
|---|---|---|---|
| `STAFF_DB_URL` | JDBC URL of the database | `jdbc:postgresql://localhost:5432/staff` | env (chart: `services-db-rw`) |
| `STAFF_DB_USER` | Database owner user; not a superuser | `staff` | env (chart: Secret `staff-db-app`) |
| `STAFF_DB_PASSWORD` | Its password | empty | env (chart: Secret `staff-db-app`) |
| `STAFF_JWT_ISSUER_URI` | Expected `iss` of tokens | `http://localhost/auth/realms/shiftify-dev` | env (chart: `oidc.issuer`) |
| `STAFF_JWT_JWK_SET_URI` | Where to fetch the signing keys | `http://localhost/auth/realms/shiftify-dev/protocol/openid-connect/certs` | env (chart: `oidc.jwkSetUri`) |
| `spring.datasource.hikari.maximum-pool-size` | Connections per pod; the owner user has 20 over all pods (infra README → Service database) | `5` | `application.yaml` |
| `spring.datasource.hikari.connection-timeout` | How long a request waits for a connection before failing with 503 (ms) | `5000` | `application.yaml` |

Chart values: `image.repository`/`tag`/`digest`, `replicas`, `oidc.*`, `route.*`, `kafka.*` (topic, retention), `resources`, and the template's `service`, `server`, `connections`, `events`, `outboxRetention`, `images`. The JVM uses at most 75% of the container's memory limit.

## TODO
Metrics and tracing, ConfigMap live reload. See [SPEC.md → TODO](SPEC.md#todo).

## CI
[`.github/workflows/ci.yml`](.github/workflows/ci.yml): every PR runs `./gradlew test bootJar` (the tests start PostgreSQL with Testcontainers). On `main` and `vX.Y.Z` tags it then builds the image, stops if Trivy finds a critical vulnerability with a fix available, pushes `ghcr.io/shiftify-rso/staff:<commit sha>` (plus the version on tags), and attaches an SPDX SBOM (Syft); image and SBOM are signed with cosign (keyless, GitHub OIDC). Dependabot opens weekly grouped update PRs. Nothing deploys from CI: Argo CD will pull new `main` images (AGENTS.md → CI).

## License
[Apache-2.0](LICENSE)
