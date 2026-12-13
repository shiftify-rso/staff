package org.shiftify.staff.employee.persistence;

import org.shiftify.staff.employee.application.CreateRequests;
import org.shiftify.staff.employee.domain.NewEmployee;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.UUID;

@Repository
class JdbcCreateRequests implements CreateRequests {
    private final JdbcClient jdbc;
    private final Tenant tenant;
    private final JsonMapper json;

    JdbcCreateRequests(JdbcClient jdbc, Tenant tenant, JsonMapper json) {
        this.jdbc = jdbc;
        this.tenant = tenant;
        this.json = json;
    }

    @Override
    public boolean reserve(UUID orgId, String key, NewEmployee request) {
        tenant.use(orgId);
        return jdbc.sql("""
                        INSERT INTO employee_create_requests (org_id, idempotency_key, request)
                        VALUES (:orgId, :key, CAST(:request AS jsonb))
                        ON CONFLICT (org_id, idempotency_key) DO NOTHING
                        """)
                .param("orgId", orgId)
                .param("key", key)
                .param("request", fingerprint(request))
                .update() == 1;
    }

    @Override
    public Previous find(UUID orgId, String key, NewEmployee request) {
        tenant.use(orgId);
        return jdbc.sql("""
                        SELECT request = CAST(:request AS jsonb) AS same_request, employee_id
                        FROM employee_create_requests
                        WHERE idempotency_key = :key
                        """)
                .param("key", key)
                .param("request", fingerprint(request))
                .query((row, number) ->
                        new Previous(row.getBoolean("same_request"), row.getObject("employee_id", UUID.class)))
                .single();
    }

    @Override
    public void complete(UUID orgId, String key, UUID employeeId) {
        tenant.use(orgId);
        jdbc.sql("UPDATE employee_create_requests SET employee_id = :employeeId WHERE idempotency_key = :key")
                .param("employeeId", employeeId)
                .param("key", key)
                .update();
    }

    private String fingerprint(NewEmployee request) {
        var fields = new LinkedHashMap<String, Object>();
        fields.put("name", request.name());
        fields.put("email", request.email());
        fields.put("role", request.role().value());
        fields.put("seniority", request.seniority().value());
        fields.put("contract_hours_per_week", request.contractHoursPerWeek());
        fields.put("department_ids", request.departmentIds());
        fields.put("skill_ids", request.skillIds());
        return json.writeValueAsString(fields);
    }
}
