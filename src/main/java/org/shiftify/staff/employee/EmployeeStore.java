package org.shiftify.staff.employee;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

@Repository
class EmployeeStore {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    EmployeeStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    void useOrganization(String orgId) {
        jdbc.sql("SELECT set_config('staff.org_id', :orgId, true)")
                .param("orgId", orgId)
                .query(String.class)
                .single();
    }

    boolean reserveRequest(String orgId, String key, String request) {
        return jdbc.sql("""
                INSERT INTO employee_create_requests (org_id, idempotency_key, request)
                VALUES (:orgId, :key, CAST(:request AS jsonb))
                ON CONFLICT (org_id, idempotency_key) DO NOTHING
                """)
                .param("orgId", orgId)
                .param("key", key)
                .param("request", request)
                .update() == 1;
    }

    SavedRequest findRequest(String orgId, String key, String request) {
        return jdbc.sql("""
                SELECT request = CAST(:request AS jsonb) AS matches, CAST(response AS text) AS response
                FROM employee_create_requests
                WHERE org_id = :orgId AND idempotency_key = :key
                """)
                .param("orgId", orgId)
                .param("key", key)
                .param("request", request)
                .query((row, number) -> new SavedRequest(row.getBoolean("matches"), row.getString("response")))
                .single();
    }

    void completeRequest(String orgId, String key, String response) {
        jdbc.sql("""
                UPDATE employee_create_requests SET response = CAST(:response AS jsonb)
                WHERE org_id = :orgId AND idempotency_key = :key
                """)
                .param("orgId", orgId)
                .param("key", key)
                .param("response", response)
                .update();
    }

    boolean insertEmployee(String orgId, EmployeeService.CreatedEmployee employee) {
        return jdbc.sql("""
                INSERT INTO employees (org_id, id, name, email, role, seniority, contract_hours_per_week,
                                       department_ids, skill_ids)
                VALUES (:orgId, :id, :name, :email, :role, :seniority, :hours,
                        CAST(:departments AS jsonb), CAST(:skills AS jsonb))
                ON CONFLICT (org_id, email) DO NOTHING
                """)
                .param("orgId", orgId)
                .param("id", employee.id())
                .param("name", employee.name())
                .param("email", employee.email())
                .param("role", employee.role())
                .param("seniority", employee.seniority())
                .param("hours", employee.contractHoursPerWeek())
                .param("departments", json.writeValueAsString(employee.departmentIds()))
                .param("skills", json.writeValueAsString(employee.skillIds()))
                .update() == 1;
    }

    void insertOutbox(UUID eventId, String orgId, UUID employeeId, String payload) {
        jdbc.sql("""
                INSERT INTO outbox (id, org_id, aggregatetype, aggregateid, type, payload)
                VALUES (:id, :orgId, 'employee', :employeeId, 'employee.created', CAST(:payload AS jsonb))
                """)
                .param("id", eventId)
                .param("orgId", orgId)
                .param("employeeId", employeeId.toString())
                .param("payload", payload)
                .update();
    }

    record SavedRequest(boolean matches, String response) {
    }
}
