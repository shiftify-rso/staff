package org.shiftify.staff.employee.application;

public class IdempotencyKeyReused extends RuntimeException {
    public IdempotencyKeyReused() {
        super("The Idempotency-Key was already used with a different employee.");
    }
}
