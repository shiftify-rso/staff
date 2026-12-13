package org.shiftify.staff.employee.persistence;

import org.shiftify.staff.employee.application.EventOutbox;
import org.shiftify.staff.employee.domain.EmployeeCreated;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;

/** Writes employee.created v1 (contracts/events/employee.created.v1.schema.json) to the outbox. */
@Repository
class OutboxEvents implements EventOutbox {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    OutboxEvents(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public void add(EmployeeCreated event) {
        var employee = event.employee();
        var payload = new LinkedHashMap<String, Object>();
        payload.put("event_id", event.eventId());
        payload.put("org_id", event.orgId());
        payload.put("occurred_at", event.occurredAt().toString());
        payload.put("employee_id", employee.id());
        payload.put("name", employee.name());
        payload.put("email", employee.email());
        payload.put("role", employee.role().value());
        payload.put("seniority", employee.seniority().value());
        payload.put("contract_hours_per_week", employee.contractHoursPerWeek());
        payload.put("department_ids", employee.departmentIds());
        payload.put("skill_ids", employee.skillIds());
        jdbc.sql("""
                        INSERT INTO outbox (id, aggregatetype, aggregateid, type, payload)
                        VALUES (:id, 'employee', :employeeId, 'employee.created', CAST(:payload AS jsonb))
                        """)
                .param("id", event.eventId())
                .param("employeeId", employee.id().toString())
                .param("payload", json.writeValueAsString(payload))
                .update();
    }
}
