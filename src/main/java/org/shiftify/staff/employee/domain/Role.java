package org.shiftify.staff.employee.domain;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Locale;

public enum Role {
    ADMIN, MANAGER, EMPLOYEE;

    public String value() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Role parse(@Nullable String value) {
        return Arrays.stream(values())
                .filter(role -> role.value().equals(value))
                .findFirst()
                .orElseThrow(() -> new InvalidEmployee(EmployeeField.ROLE, Violation.INVALID_ROLE));
    }
}
