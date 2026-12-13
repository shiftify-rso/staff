package org.shiftify.staff.employee.api;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class EmployeeCreateTest extends StaffApiTest {

    @Test
    void createsEmployeeAndEmployeeCreatedEventInOneTransaction() throws Exception {
        var response = post(admin(org), employee("  Ana Novak ", "Ana@Example.test"), null);

        assertThat(response.statusCode()).isEqualTo(201);
        var created = body(response);
        assertThat(created.path("name").asString()).isEqualTo("Ana Novak");
        assertThat(created.path("email").asString()).isEqualTo("ana@example.test");
        assertThat(created.path("contract_hours_per_week").asInt()).isEqualTo(40);
        assertThat(created.path("department_ids").isEmpty()).isTrue();

        var events = events(org);
        assertThat(events).hasSize(1);
        var event = events.getFirst();
        assertThat(event.path("org_id").asString()).isEqualTo(org.toString());
        assertThat(event.path("employee_id").asString()).isEqualTo(created.path("id").asString());
        assertThat(event.path("seniority").asString()).isEqualTo("junior");
        assertThat(event.path("contract_hours_per_week").asInt()).isEqualTo(40);
        assertThat(event.path("skill_ids").isArray()).isTrue();
        assertThat(event.path("occurred_at").asString()).isNotBlank();
        assertThat(event.path("event_id").asString()).isNotBlank();
    }

    @Test
    void retryWithSameKeyReturnsTheSameEmployeeOnce() throws Exception {
        var request = employee("Ana", "ana@example.test");
        var first = CompletableFuture.supplyAsync(() -> send(request, "form-1"));
        var second = CompletableFuture.supplyAsync(() -> send(request, "form-1"));

        assertThat(first.get().statusCode()).isEqualTo(201);
        assertThat(second.get().statusCode()).isEqualTo(201);
        assertThat(body(first.get())).isEqualTo(body(second.get()));
        assertThat(events(org)).hasSize(1);

        var reused = post(admin(org), employee("Ana", "changed@example.test"), "form-1");
        assertThat(reused.statusCode()).isEqualTo(409);
        assertThat(body(reused).path("code").asString()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void emailIsUniquePerOrganization() throws Exception {
        assertThat(post(admin(org), employee("Ana", "ana@example.test"), null).statusCode()).isEqualTo(201);

        var duplicate = post(admin(org), employee("Ana", "ANA@example.test"), null);
        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(body(duplicate).path("field").asString()).isEqualTo("email");
        assertThat(body(duplicate).path("code").asString()).isEqualTo("EMAIL_TAKEN");

        var otherOrg = UUID.randomUUID();
        assertThat(post(admin(otherOrg), employee("Ana", "ana@example.test"), null).statusCode()).isEqualTo(201);
        assertThat(events(org)).hasSize(1);
    }

    @Test
    void validationErrorsNameTheApiField() throws Exception {
        assertError(employee("", "ana@example.test"), "name", "NAME_REQUIRED");
        assertError(employee("Ana", "not-an-email"), "email", "INVALID_EMAIL");
        assertError(with("contract_hours_per_week", 81), "contract_hours_per_week", "HOURS_OUT_OF_RANGE");
        assertError(with("role", "owner"), "role", "INVALID_ROLE");
        assertError(with("seniority", null), "seniority", "INVALID_SENIORITY");
        assertError(with("department_ids", List.of(UUID.randomUUID())), "department_ids", "ASSIGNMENTS_NOT_SUPPORTED");
        assertThat(events(org)).isEmpty();
    }

    @Test
    void rejectsCallersWithoutAdminRoleOrOrganization() throws Exception {
        var request = employee("Ana", "ana@example.test");
        assertThat(post(null, request, null).statusCode()).isEqualTo(401);
        assertThat(post("manager." + org, request, null).statusCode()).isEqualTo(403);

        var noOrg = post("admin.", request, null);
        assertThat(noOrg.statusCode()).isEqualTo(403);
        assertThat(body(noOrg).path("code").asString()).isEqualTo("ORGANIZATION_REQUIRED");
        assertThat(post("admin.not-a-uuid", request, null).statusCode()).isEqualTo(403);

        var badKey = post(admin(org), request, "with space");
        assertThat(badKey.statusCode()).isEqualTo(400);
        assertThat(body(badKey).path("code").asString()).isEqualTo("INVALID_IDEMPOTENCY_KEY");
    }

    @Test
    void failedOutboxWriteRollsBackEmployeeAndKey() throws Exception {
        var email = org + "@example.test";
        try (var db = superuser(); var sql = db.createStatement()) {
            sql.execute("""
                    CREATE FUNCTION reject_outbox() RETURNS trigger LANGUAGE plpgsql AS $$
                    BEGIN
                        IF NEW.payload ->> 'email' = TG_ARGV[0] THEN
                            RAISE EXCEPTION 'outbox write rejected by test';
                        END IF;
                        RETURN NEW;
                    END $$""");
            sql.execute("CREATE TRIGGER reject_outbox BEFORE INSERT ON outbox FOR EACH ROW "
                    + "EXECUTE FUNCTION reject_outbox('" + email + "')");
        }
        try {
            assertThat(post(admin(org), employee("Ana", email), "form-1").statusCode()).isEqualTo(500);
        } finally {
            try (var db = superuser(); var sql = db.createStatement()) {
                sql.execute("DROP TRIGGER reject_outbox ON outbox");
                sql.execute("DROP FUNCTION reject_outbox()");
            }
        }
        assertThat(post(admin(org), employee("Ana", email), "form-1").statusCode()).isEqualTo(201);
        assertThat(events(org)).hasSize(1);
    }

    @Test
    void databaseFollowsTheServiceDatabaseRules() throws Exception {
        try (var db = superuser(); var sql = db.createStatement()) {
            var rls = sql.executeQuery("""
                    SELECT relname, relrowsecurity, relforcerowsecurity FROM pg_class
                    WHERE relname IN ('employees', 'employee_create_requests', 'outbox') ORDER BY relname""");
            var tables = new ArrayList<String>();
            while (rls.next()) {
                tables.add(rls.getString(1) + ":" + rls.getBoolean(2) + ":" + rls.getBoolean(3));
            }
            assertThat(tables).containsExactly(
                    "employee_create_requests:true:true", "employees:true:true", "outbox:false:false");

            var debezium = sql.executeQuery("""
                    SELECT has_table_privilege('staff_debezium', 'outbox', 'SELECT'),
                           has_table_privilege('staff_debezium', 'employees', 'SELECT'),
                           has_database_privilege('staff_debezium', 'staff', 'CONNECT'),
                           has_database_privilege('public', 'staff', 'CONNECT')""");
            debezium.next();
            assertThat(List.of(debezium.getBoolean(1), debezium.getBoolean(2), debezium.getBoolean(3),
                    debezium.getBoolean(4))).containsExactly(true, false, true, false);
        }
    }

    private void assertError(Map<String, ?> request, String field, String code) throws Exception {
        var response = post(admin(org), request, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(body(response).path("field").asString()).isEqualTo(field);
        assertThat(body(response).path("code").asString()).isEqualTo(code);
    }

    private static Map<String, Object> with(String field, Object value) {
        var request = new HashMap<>(employee("Ana", "ana@example.test"));
        request.put(field, value);
        return request;
    }

    private HttpResponse<String> send(Map<String, ?> request, String key) {
        try {
            return post(admin(org), request, key);
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }

    private List<JsonNode> events(UUID orgId) throws SQLException {
        try (var db = superuser(); var query = db.prepareStatement("""
                SELECT payload::text FROM outbox
                WHERE type = 'employee.created' AND payload ->> 'org_id' = ? ORDER BY created_at""")) {
            query.setString(1, orgId.toString());
            var rows = query.executeQuery();
            var events = new ArrayList<JsonNode>();
            while (rows.next()) {
                events.add(json.readTree(rows.getString(1)));
            }
            return events;
        }
    }
}
