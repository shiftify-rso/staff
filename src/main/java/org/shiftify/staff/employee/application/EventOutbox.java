package org.shiftify.staff.employee.application;

import org.shiftify.staff.employee.domain.EmployeeCreated;

/** Writes events in the caller's transaction; Debezium publishes them after the commit. */
public interface EventOutbox {
    void add(EmployeeCreated event);
}
