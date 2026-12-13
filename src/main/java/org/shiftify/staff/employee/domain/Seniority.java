package org.shiftify.staff.employee.domain;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Locale;

public enum Seniority {
    INTERN, JUNIOR, MID, SENIOR;

    public String value() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Seniority parse(@Nullable String value) {
        return Arrays.stream(values())
                .filter(seniority -> seniority.value().equals(value))
                .findFirst()
                .orElseThrow(() -> new InvalidEmployee(EmployeeField.SENIORITY, Violation.INVALID_SENIORITY));
    }
}
