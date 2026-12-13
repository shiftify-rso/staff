package org.shiftify.staff.employee.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NewEmployeeTest {

    @Test
    void normalizesNameEmailAndHours() {
        var employee = employee(" Ana Novak ", " Ana@Example.TEST", new BigDecimal("37.50"));

        assertThat(employee.name()).isEqualTo("Ana Novak");
        assertThat(employee.email()).isEqualTo("ana@example.test");
        assertThat(employee.contractHoursPerWeek()).isEqualTo(new BigDecimal("37.5"));
        assertThat(employee(" Ana", "ana@example.test", new BigDecimal("40.0")).contractHoursPerWeek().toPlainString())
                .isEqualTo("40");
    }

    @Test
    void rejectsInvalidValuesWithTheirField() {
        assertViolation(() -> employee("  ", "ana@example.test", BigDecimal.TEN), EmployeeField.NAME,
                Violation.NAME_REQUIRED);
        assertViolation(() -> employee("a".repeat(201), "ana@example.test", BigDecimal.TEN), EmployeeField.NAME,
                Violation.NAME_TOO_LONG);
        assertViolation(() -> employee("Ana", "ana@", BigDecimal.TEN), EmployeeField.EMAIL, Violation.INVALID_EMAIL);
        assertViolation(() -> employee("Ana", "ana@example.test", BigDecimal.ZERO),
                EmployeeField.CONTRACT_HOURS_PER_WEEK, Violation.HOURS_OUT_OF_RANGE);
        assertViolation(() -> employee("Ana", "ana@example.test", new BigDecimal("80.01")),
                EmployeeField.CONTRACT_HOURS_PER_WEEK, Violation.HOURS_OUT_OF_RANGE);
        assertViolation(() -> new NewEmployee("Ana", "ana@example.test", Role.EMPLOYEE, Seniority.MID, BigDecimal.TEN,
                List.of(), List.of(UUID.randomUUID())), EmployeeField.SKILL_IDS, Violation.ASSIGNMENTS_NOT_SUPPORTED);
        assertViolation(() -> Role.parse("Admin"), EmployeeField.ROLE, Violation.INVALID_ROLE);
    }

    private static NewEmployee employee(String name, String email, BigDecimal hours) {
        return new NewEmployee(name, email, Role.EMPLOYEE, Seniority.JUNIOR, hours, null, null);
    }

    private static void assertViolation(Runnable create, EmployeeField field, Violation violation) {
        assertThatThrownBy(create::run)
                .isInstanceOfSatisfying(InvalidEmployee.class, error -> {
                    assertThat(error.field()).isEqualTo(field);
                    assertThat(error.violation()).isEqualTo(violation);
                });
    }
}
