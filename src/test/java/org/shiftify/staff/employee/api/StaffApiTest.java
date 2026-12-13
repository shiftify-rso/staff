package org.shiftify.staff.employee.api;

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
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs staff over HTTP against PostgreSQL in a container. The service connects as the non-superuser owner,
 * so row-level security applies as on services-db. A bearer token is "role.orgId" (see {@link TestTokens}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(StaffApiTest.TestTokens.class)
abstract class StaffApiTest {
    static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18-alpine")
            .withDatabaseName("staff")
            .withInitScript("test-database.sql");

    static {
        DATABASE.start();
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", DATABASE::getJdbcUrl);
        properties.add("spring.datasource.username", () -> "staff");
        properties.add("spring.datasource.password", () -> "staff");
    }

    @LocalServerPort
    int port;
    @Autowired
    JsonMapper json;

    final HttpClient http = HttpClient.newHttpClient();
    final UUID org = UUID.randomUUID();

    HttpResponse<String> post(String token, Map<String, ?> body, String idempotencyKey) throws Exception {
        var request = HttpRequest.newBuilder(uri("/v1/employees"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> get(String token, String path) throws Exception {
        var request = HttpRequest.newBuilder(uri(path)).GET();
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    JsonNode body(HttpResponse<String> response) {
        return json.readTree(response.body());
    }

    static Map<String, Object> employee(String name, String email) {
        return Map.of("name", name, "email", email, "role", "employee", "seniority", "junior",
                "contract_hours_per_week", 40);
    }

    static String admin(UUID org) {
        return "admin." + org;
    }

    /** A superuser connection, which bypasses row-level security. */
    static Connection superuser() throws SQLException {
        return DriverManager.getConnection(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestTokens {
        @Bean
        JwtDecoder testJwtDecoder() {
            return token -> {
                var parts = token.split("\\.", 2);
                var claims = Jwt.withTokenValue(token).header("alg", "RS256").subject("api-test")
                        .claim("realm_access", Map.of("roles", List.of(parts[0])));
                if (parts.length > 1 && !parts[1].isEmpty()) {
                    claims.claim("org_id", parts[1]);
                }
                return claims.build();
            };
        }
    }
}
