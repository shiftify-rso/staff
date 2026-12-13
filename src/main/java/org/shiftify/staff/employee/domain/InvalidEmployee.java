package org.shiftify.staff.employee.domain;

public class InvalidEmployee extends RuntimeException {
    private final EmployeeField field;
    private final Violation violation;

    public InvalidEmployee(EmployeeField field, Violation violation) {
        super(violation + " on " + field);
        this.field = field;
        this.violation = violation;
    }

    public EmployeeField field() {
        return field;
    }

    public Violation violation() {
        return violation;
    }
}
