package org.shiftify.staff.employee.api;

import org.jspecify.annotations.Nullable;
import org.shiftify.staff.employee.domain.NewEmployee;
import org.shiftify.staff.employee.domain.Role;
import org.shiftify.staff.employee.domain.Seniority;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

record EmployeeRequest(
        @Nullable String name,
        @Nullable String email,
        @Nullable String role,
        @Nullable String seniority,
        @Nullable BigDecimal contractHoursPerWeek,
        @Nullable List<UUID> departmentIds,
        @Nullable List<UUID> skillIds) {

    NewEmployee toNewEmployee() {
        return new NewEmployee(name, email, Role.parse(role), Seniority.parse(seniority), contractHoursPerWeek,
                departmentIds, skillIds);
    }
}
