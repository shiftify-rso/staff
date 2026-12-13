package org.shiftify.staff.employee.application;

public class UnknownCursor extends RuntimeException {
    public UnknownCursor() {
        super("The cursor does not point to an employee of the organization.");
    }
}
