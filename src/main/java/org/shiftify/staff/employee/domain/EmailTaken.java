package org.shiftify.staff.employee.domain;

public class EmailTaken extends RuntimeException {
    public EmailTaken() {
        super("An employee with this email already exists in the organization.");
    }
}
