package org.shiftify.staff.employee.domain;

import java.time.Instant;
import java.util.UUID;

public record EmployeeCreated(UUID eventId, UUID orgId, Employee employee, Instant occurredAt) {
}
