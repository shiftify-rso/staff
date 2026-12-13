package org.shiftify.staff.employee.application;

import org.shiftify.staff.employee.domain.NewEmployee;

import java.util.UUID;

/** Remembers creates by Idempotency-Key, so a retried request returns the employee the first one created. */
public interface CreateRequests {
    /** Returns false when the key is already taken; waits while another transaction holds it. */
    boolean reserve(UUID orgId, String key, NewEmployee request);

    Previous find(UUID orgId, String key, NewEmployee request);

    void complete(UUID orgId, String key, UUID employeeId);

    record Previous(boolean sameRequest, UUID employeeId) {
    }
}
