package org.shiftify.staff.employee.application;

import org.jspecify.annotations.Nullable;
import org.shiftify.staff.employee.domain.EmailTaken;
import org.shiftify.staff.employee.domain.Employee;
import org.shiftify.staff.employee.domain.EmployeeCreated;
import org.shiftify.staff.employee.domain.NewEmployee;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class EmployeeService {
    private final EmployeeStore employees;
    private final CreateRequests requests;
    private final EventOutbox outbox;
    private final Clock clock;

    EmployeeService(EmployeeStore employees, CreateRequests requests, EventOutbox outbox, Clock clock) {
        this.employees = employees;
        this.requests = requests;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Stores the employee and its employee.created event in one transaction. */
    @Transactional
    public Employee create(UUID orgId, NewEmployee request, @Nullable String idempotencyKey) {
        if (idempotencyKey != null && !requests.reserve(orgId, idempotencyKey, request)) {
            return replay(orgId, idempotencyKey, request);
        }
        var employee = request.withId(UUID.randomUUID());
        if (!employees.insert(orgId, employee)) {
            throw new EmailTaken();
        }
        outbox.add(new EmployeeCreated(UUID.randomUUID(), orgId, employee, clock.instant()));
        if (idempotencyKey != null) {
            requests.complete(orgId, idempotencyKey, employee.id());
        }
        return employee;
    }

    @Transactional(readOnly = true)
    public EmployeePage list(UUID orgId, int limit, @Nullable UUID after) {
        var page = employees.page(orgId, after, limit + 1);
        return page.size() > limit
                ? new EmployeePage(List.copyOf(page.subList(0, limit)), true)
                : new EmployeePage(page, false);
    }

    @Transactional(readOnly = true)
    public Optional<Employee> find(UUID orgId, UUID id) {
        return employees.find(orgId, id);
    }

    private Employee replay(UUID orgId, String key, NewEmployee request) {
        var previous = requests.find(orgId, key, request);
        if (!previous.sameRequest()) {
            throw new IdempotencyKeyReused();
        }
        return employees.find(orgId, previous.employeeId())
                .orElseThrow(() -> new IllegalStateException("Idempotent create points to a missing employee"));
    }
}
