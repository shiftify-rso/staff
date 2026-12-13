package org.shiftify.staff.employee.domain;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A valid employee before it has an id. Department and skill lists stay empty until staff serves those directories.
 */
public record NewEmployee(
        String name,
        String email,
        Role role,
        Seniority seniority,
        BigDecimal contractHoursPerWeek,
        List<UUID> departmentIds,
        List<UUID> skillIds) {

    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final BigDecimal MAX_HOURS = BigDecimal.valueOf(80);

    public NewEmployee(@Nullable String name, @Nullable String email, Role role, Seniority seniority,
                       @Nullable BigDecimal contractHoursPerWeek, @Nullable List<UUID> departmentIds,
                       @Nullable List<UUID> skillIds) {
        this.name = validName(name);
        this.email = validEmail(email);
        this.role = role;
        this.seniority = seniority;
        this.contractHoursPerWeek = validHours(contractHoursPerWeek);
        this.departmentIds = unassigned(departmentIds, EmployeeField.DEPARTMENT_IDS);
        this.skillIds = unassigned(skillIds, EmployeeField.SKILL_IDS);
    }

    public Employee withId(UUID id) {
        return new Employee(id, name, email, role, seniority, contractHoursPerWeek, departmentIds, skillIds);
    }

    private static String validName(@Nullable String name) {
        var stripped = name == null ? "" : name.strip();
        if (stripped.isEmpty()) {
            throw new InvalidEmployee(EmployeeField.NAME, Violation.NAME_REQUIRED);
        }
        if (stripped.length() > 200) {
            throw new InvalidEmployee(EmployeeField.NAME, Violation.NAME_TOO_LONG);
        }
        return stripped;
    }

    private static String validEmail(@Nullable String email) {
        var normalized = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || !EMAIL.matcher(normalized).matches()) {
            throw new InvalidEmployee(EmployeeField.EMAIL, Violation.INVALID_EMAIL);
        }
        return normalized;
    }

    private static BigDecimal validHours(@Nullable BigDecimal hours) {
        if (hours == null || hours.signum() <= 0 || hours.compareTo(MAX_HOURS) > 0) {
            throw new InvalidEmployee(EmployeeField.CONTRACT_HOURS_PER_WEEK, Violation.HOURS_OUT_OF_RANGE);
        }
        var stripped = hours.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static List<UUID> unassigned(@Nullable List<UUID> ids, EmployeeField field) {
        if (ids != null && !ids.isEmpty()) {
            throw new InvalidEmployee(field, Violation.ASSIGNMENTS_NOT_SUPPORTED);
        }
        return List.of();
    }
}
