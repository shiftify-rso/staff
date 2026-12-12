# staff

People directory: departments, positions, skills and employees.

Part of [Shiftify](https://github.com/shiftify-rso/shiftify). See the [general spec](https://github.com/shiftify-rso/shiftify/blob/main/docs/SPEC.md).

| | |
|---|---|
| Tier | generic |
| Owns | Department, Position, Skill, Employee |
| Spec | [SPEC.md](SPEC.md) |

## Employee creation

`POST /v1/employees` stores the employee and an `employee.created` outbox row in one transaction. The admin role and organization identifier come from the JWT. See [OpenAPI](contracts/openapi.yaml) for example requests and responses.

Run with Java 25 and a dedicated PostgreSQL database. The database owner used locally must be a non-superuser without `BYPASSRLS`. Flyway creates the tables and tenant policies at startup. Set `STAFF_DB_URL`, `STAFF_DB_USER`, `STAFF_DB_PASSWORD`, `STAFF_JWT_ISSUER_URI` and `STAFF_JWT_JWK_SET_URI` as needed, then run `./gradlew bootRun`. Defaults are in [SPEC.md](SPEC.md#config--secrets).

The health endpoints are `/actuator/health/liveness` and `/actuator/health/readiness`. To run the test suite against a disposable PostgreSQL database:

```bash
export STAFF_TEST_DB_URL=jdbc:postgresql://localhost:5432/staff_test
export STAFF_TEST_DB_USER=staff
# Set STAFF_TEST_DB_PASSWORD from your local database credentials.
./gradlew test
```

The integration test supplies its own JWT decoder and skips when `STAFF_TEST_DB_URL` is unset. It runs migrations, writes test data and temporarily installs a trigger in the test database.

## Local Kubernetes

In the platform's `infra` repo, run `make up PROFILE=all SERVICES=staff`. The workspace must locate the `staff` repo as described in the platform README. Tilt builds the JAR with the local Java 25 toolchain, packages it into a runtime image, runs schema registration with Python 3, and deploys the [staff Helm chart](deploy/chart). When adding `staff` to an already-running Tilt session, stop the foreground Tilt command and restart it with `SERVICES=staff`. The kind cluster and cached images stay in place.

The route is `http://localhost/api/staff/v1/employees` and expects a Keycloak admin token with an `org_id` claim. Envoy rewrites the route to `/v1/employees` on the service. In a separate shell from the `staff` repo, run `bash scripts/smoke-kind.sh` to create a test employee, retry the same request, and verify the Kafka event. The smoke script uses the local dev admin credentials from Kubernetes and leaves the unique test employee in the dev database.

Debezium emits to `staff.employee.v1`. See [AsyncAPI](contracts/asyncapi.yaml) for the key, header, and payload contract. The local staff setup registers the payload schema with backward compatibility in Apicurio.

## License
[Apache-2.0](LICENSE)
