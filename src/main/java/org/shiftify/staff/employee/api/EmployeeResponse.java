package org.shiftify.staff.employee.api;

import org.shiftify.staff.employee.domain.Employee;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

record EmployeeResponse(
        UUID id,
        String name,
        String email,
        String role,
        String seniority,
        BigDecimal contractHoursPerWeek,
        List<UUID> departmentIds,
        List<UUID> skillIds) {

    static EmployeeResponse of(Employee employee) {
        return new EmployeeResponse(employee.id(), employee.name(), employee.email(), employee.role().value(),
                employee.seniority().value(), employee.contractHoursPerWeek(), employee.departmentIds(),
                employee.skillIds());
    }
}
