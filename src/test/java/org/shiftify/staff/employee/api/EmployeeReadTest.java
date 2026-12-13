package org.shiftify.staff.employee.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EmployeeReadTest extends StaffApiTest {
    private final List<String> ids = new ArrayList<>();

    @BeforeEach
    void createEmployees() throws Exception {
        for (var name : List.of("cene", "Bojan", "ana", "Ana")) {
            var response = post(admin(org), employee(name, UUID.randomUUID() + "@example.test"), null);
            assertThat(response.statusCode()).isEqualTo(201);
            ids.add(body(response).path("id").asString());
        }
    }

    @Test
    void pagesThroughEmployeesByNameThenId() throws Exception {
        var first = body(get(admin(org), "/v1/employees?limit=3"));
        assertThat(names(first)).hasSize(3);
        assertThat(names(first).subList(0, 2)).containsExactlyInAnyOrder("ana", "Ana");
        assertThat(names(first).get(2)).isEqualTo("Bojan");
        assertThat(first.path("has_more").asBoolean()).isTrue();

        var cursor = first.path("items").get(2).path("cursor").asString();
        var second = body(get(admin(org), "/v1/employees?limit=3&cursor=" + cursor));
        assertThat(names(second)).containsExactly("cene");
        assertThat(second.path("has_more").asBoolean()).isFalse();

        var all = body(get("manager." + org, "/v1/employees"));
        assertThat(names(all)).hasSize(4);
    }

    @Test
    void listsOnlyTheCallersOrganization() throws Exception {
        var other = body(get(admin(UUID.randomUUID()), "/v1/employees"));
        assertThat(other.path("items").isEmpty()).isTrue();
        assertThat(other.path("has_more").asBoolean()).isFalse();
    }

    @Test
    void getsOneEmployeeOfTheCallersOrganization() throws Exception {
        var found = get("manager." + org, "/v1/employees/" + ids.getFirst());
        assertThat(found.statusCode()).isEqualTo(200);
        assertThat(body(found).path("name").asString()).isEqualTo("cene");

        var otherOrg = get(admin(UUID.randomUUID()), "/v1/employees/" + ids.getFirst());
        assertThat(otherOrg.statusCode()).isEqualTo(404);
        assertThat(body(otherOrg).path("code").asString()).isEqualTo("EMPLOYEE_NOT_FOUND");
        assertThat(get(admin(org), "/v1/employees/not-a-uuid").statusCode()).isEqualTo(404);
    }

    @Test
    void rejectsInvalidPagingAndEmployeeRole() throws Exception {
        assertCode(get(admin(org), "/v1/employees?limit=0"), 400, "INVALID_LIMIT");
        assertCode(get(admin(org), "/v1/employees?limit=101"), 400, "INVALID_LIMIT");
        assertCode(get(admin(org), "/v1/employees?cursor=nonsense"), 400, "INVALID_CURSOR");

        var foreignCursor = body(get(admin(org), "/v1/employees?limit=1")).path("items").get(0).path("cursor");
        assertCode(get(admin(UUID.randomUUID()), "/v1/employees?cursor=" + foreignCursor.asString()), 400,
                "INVALID_CURSOR");

        assertThat(get("employee." + org, "/v1/employees").statusCode()).isEqualTo(403);
        assertThat(get("employee." + org, "/v1/employees/" + ids.getFirst()).statusCode()).isEqualTo(403);
        assertThat(get(null, "/v1/employees").statusCode()).isEqualTo(401);
    }

    private static List<String> names(JsonNode page) {
        var names = new ArrayList<String>();
        page.path("items").forEach(item -> names.add(item.path("employee").path("name").asString()));
        return names;
    }

    private void assertCode(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(body(response).path("code").asString()).isEqualTo(code);
    }
}
