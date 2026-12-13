package org.shiftify.staff.employee.application;

import org.jspecify.annotations.Nullable;
import org.shiftify.staff.employee.domain.Employee;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeStore {
    /** Stores the employee, or returns false when its email is already used in the organization. */
    boolean insert(UUID orgId, Employee employee);

    Optional<Employee> find(UUID orgId, UUID id);

    /**
     * Employees ordered by name (case-insensitive), then id, starting after the employee {@code after}.
     *
     * @throws UnknownCursor when {@code after} is not an employee of the organization
     */
    List<Employee> page(UUID orgId, @Nullable UUID after, int limit);
}
