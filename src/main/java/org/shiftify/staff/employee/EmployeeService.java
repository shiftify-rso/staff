package org.shiftify.staff.employee;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

@Service
class EmployeeService {
    private final EmployeeStore store;
    private final JsonMapper json;

    EmployeeService(EmployeeStore store, JsonMapper json) {
        this.store = store;
        this.json = json;
    }

    @Transactional
    public CreatedEmployee create(String orgId, String idempotencyKey, EmployeeController.CreateEmployee input) {
        store.useOrganization(orgId);

        if (idempotencyKey != null) {
            String request = json.writeValueAsString(input);
            if (!store.reserveRequest(orgId, idempotencyKey, request)) {
                var previous = store.findRequest(orgId, idempotencyKey, request);
                if (!previous.matches()) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Idempotency-Key was already used with a different employee request.");
                }
                return json.readValue(previous.response(), CreatedEmployee.class);
            }
        }

        var employee = new CreatedEmployee(UUID.randomUUID(), input.name(), input.email(), input.role(),
                input.seniority(), input.contractHoursPerWeek(), input.departmentIds(), input.skillIds());
        if (!store.insertEmployee(orgId, employee)) {
            var conflict = new ResponseStatusException(HttpStatus.CONFLICT,
                    "An employee with this email already exists in the organization.");
            conflict.getBody().setProperty("field", "email");
            conflict.getBody().setProperty("code", "EMAIL_TAKEN");
            throw conflict;
        }

        UUID eventId = UUID.randomUUID();
        var event = new LinkedHashMap<String, Object>();
        event.put("event_id", eventId);
        event.put("org_id", orgId);
        event.put("employee_id", employee.id());
        event.put("name", employee.name());
        event.put("email", employee.email());
        event.put("role", employee.role());
        event.put("department_ids", employee.departmentIds());
        store.insertOutbox(eventId, orgId, employee.id(), json.writeValueAsString(event));

        if (idempotencyKey != null) {
            store.completeRequest(orgId, idempotencyKey, json.writeValueAsString(employee));
        }
        return employee;
    }

    record CreatedEmployee(
            UUID id, String name, String email, String role, String seniority, BigDecimal contractHoursPerWeek,
            List<UUID> departmentIds, List<UUID> skillIds) {
    }
}
