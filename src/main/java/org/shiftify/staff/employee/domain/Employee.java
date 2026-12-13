package org.shiftify.staff.employee.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record Employee(
        UUID id,
        String name,
        String email,
        Role role,
        Seniority seniority,
        BigDecimal contractHoursPerWeek,
        List<UUID> departmentIds,
        List<UUID> skillIds) {

    public Employee {
        departmentIds = List.copyOf(departmentIds);
        skillIds = List.copyOf(skillIds);
    }
}
