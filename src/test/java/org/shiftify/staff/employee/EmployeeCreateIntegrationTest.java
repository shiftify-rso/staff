package org.shiftify.staff.employee;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@EnabledIfEnvironmentVariable(named = "STAFF_TEST_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(EmployeeCreateIntegrationTest.TestTokens.class)
class EmployeeCreateIntegrationTest {
    @LocalServerPort
    int port;
    @Autowired
    DataSource database;
    @Autowired
    JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String org = "test-" + UUID.randomUUID();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("STAFF_TEST_DB_URL"));
        properties.add("spring.datasource.username", () -> System.getenv("STAFF_TEST_DB_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("STAFF_TEST_DB_PASSWORD"));
    }

    @BeforeEach
    void verifyDatabaseAccountCannotBypassRls() throws SQLException {
        try (var connection = database.getConnection(); var statement = connection.createStatement();
                var result = statement.executeQuery("""
                        SELECT rolsuper, rolbypassrls FROM pg_roles WHERE rolname = current_user
                        """)) {
            result.next();
            assertFalse(result.getBoolean("rolsuper"), "Integration database user must not be a superuser");
            assertFalse(result.getBoolean("rolbypassrls"), "Integration database user must enforce RLS");
        }
    }

    @Test
    void concurrentReplayCreatesOneEmployeeAndOneOutboxRowPerOrganization() throws Exception {
        var request = request(org, "admin", "form-submit", "Ana@example.test", "Ana");
        var first = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var second = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var created = first.get();
        var replay = second.get();
        assertEquals(201, created.statusCode(), created.body());
        assertEquals(201, replay.statusCode(), replay.body());
        var employee = json.readTree(created.body());
        assertEquals(employee, json.readTree(replay.body()));
        assertEquals("ana@example.test", employee.path("email").asText());
        assertEquals(List.of("employee.created:" + employee.path("id").asText() + ":" + org), events(org));
        assertEquals(List.of(), events(null));
        assertEquals(List.of(), events(org + "-other"));
        assertEquals(409, send(request(org, "admin", "form-submit", "changed@example.test", "Ana")).statusCode());
        assertEquals(409, send(request(org, "admin", "different-key", "ANA@example.test", "Ana")).statusCode());
        assertEquals(201, send(request(org + "-other", "admin", "form-submit", "ana@example.test", "Ana")).statusCode());
        assertEquals(1, countEmployees(org));
        assertEquals(1, countEmployees(org + "-other"));
        assertEquals(0, countEmployees(null));
    }

    @Test
    void rejectsUnauthorizedAndInvalidRequests() throws Exception {
        assertEquals(401, send(request(null, null, null, "ana@example.test", "Ana")).statusCode());
        assertEquals(403, send(request(org, "employee", null, "ana@example.test", "Ana")).statusCode());
        assertEquals(403, send(request(null, "admin", null, "ana@example.test", "Ana")).statusCode());
        var invalid = send(request(org, "admin", null, "ana@example.test", ""));
        assertEquals(400, invalid.statusCode(), invalid.body());
        assertEquals("NAME_REQUIRED", json.readTree(invalid.body()).path("code").asText());
        var assignment = send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/employees"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer admin." + org)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of(
                        "name", "Ana", "email", "ana@example.test", "role", "employee", "seniority", "junior",
                        "contract_hours_per_week", 40, "department_ids", List.of(UUID.randomUUID())))))
                .build());
        assertEquals(400, assignment.statusCode(), assignment.body());
        assertEquals("ASSIGNMENTS_NOT_SUPPORTED", json.readTree(assignment.body()).path("code").asText());
        assertEquals(0, countEmployees(org));
    }

    @Test
    void outboxFailureRollsBackEmployeeAndIdempotencyReservation() throws Exception {
        String email = org + "@example.test";
        execute("""
                CREATE FUNCTION staff_test_reject_outbox() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.payload ->> 'email' = TG_ARGV[0] THEN
                        RAISE EXCEPTION 'outbox write rejected by integration test';
                    END IF;
                    RETURN NEW;
                END
                $$
                """);
        try {
            execute("""
                    CREATE TRIGGER staff_test_reject_outbox BEFORE INSERT ON outbox
                    FOR EACH ROW EXECUTE FUNCTION staff_test_reject_outbox('%s')
                    """.formatted(email));
            assertEquals(500, send(request(org, "admin", "form-submit", email, "Ana")).statusCode());
            assertEquals(0, countEmployees(org));
            assertEquals(List.of(), events(org));
        } finally {
            execute("DROP TRIGGER IF EXISTS staff_test_reject_outbox ON outbox");
            execute("DROP FUNCTION staff_test_reject_outbox()");
        }
        assertEquals(201, send(request(org, "admin", "form-submit", email, "Ana")).statusCode());
        assertEquals(1, countEmployees(org));
        assertEquals(1, events(org).size());
    }

    private HttpRequest request(String tenant, String role, String key, String email, String name) {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/employees"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of(
                        "name", name,
                        "email", email,
                        "role", "employee",
                        "seniority", "junior",
                        "contract_hours_per_week", 40))));
        if (role != null) {
            builder.header("Authorization", "Bearer " + role + "." + (tenant == null ? "" : tenant));
        }
        if (key != null) {
            builder.header("Idempotency-Key", key);
        }
        return builder.build();
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private List<String> events(String tenant) throws SQLException {
        try (var connection = database.getConnection()) {
            selectTenant(connection, tenant);
            try (var statement = connection.createStatement(); var rows = statement.executeQuery(
                    "SELECT type || ':' || aggregateid || ':' || (payload ->> 'org_id') FROM outbox")) {
                var events = new java.util.ArrayList<String>();
                while (rows.next()) {
                    events.add(rows.getString(1));
                }
                return events;
            }
        }
    }

    private int countEmployees(String tenant) throws SQLException {
        try (var connection = database.getConnection()) {
            selectTenant(connection, tenant);
            try (var statement = connection.createStatement();
                    var result = statement.executeQuery("SELECT count(*) FROM employees")) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    private void selectTenant(java.sql.Connection connection, String tenant) throws SQLException {
        connection.setAutoCommit(false);
        if (tenant != null) {
            try (var statement = connection.prepareStatement("SELECT set_config('staff.org_id', ?, true)")) {
                statement.setString(1, tenant);
                statement.executeQuery().close();
            }
        }
    }

    private void execute(String sql) throws SQLException {
        try (var connection = database.getConnection(); var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestTokens {
        @Bean
        JwtDecoder testJwtDecoder() {
            return token -> {
                String[] parts = token.split("\\.", 2);
                var claims = Jwt.withTokenValue(token).header("alg", "RS256").subject("integration-test")
                        .claim("realm_access", Map.of("roles", List.of(parts[0])));
                if (!parts[1].isEmpty()) {
                    claims.claim("org_id", parts[1]);
                }
                return claims.build();
            };
        }
    }
}
