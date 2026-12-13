package org.shiftify.staff.employee.api;

import org.jspecify.annotations.Nullable;
import org.shiftify.staff.employee.application.EmployeeService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/v1/employees")
class EmployeeController {
    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[!-~]{1,128}");
    private static final Pattern PAGE_SIZE = Pattern.compile("[1-9][0-9]{0,2}");
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 100;

    private final EmployeeService employees;

    EmployeeController(EmployeeService employees) {
        this.employees = employees;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    EmployeeResponse create(@AuthenticationPrincipal Jwt token,
                            @RequestHeader(name = "Idempotency-Key", required = false) @Nullable String idempotencyKey,
                            @RequestBody EmployeeRequest request) {
        var orgId = Organization.of(token);
        if (idempotencyKey != null && !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw ApiProblem.badRequest(null, "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must be 1 to 128 visible ASCII characters.");
        }
        return EmployeeResponse.of(employees.create(orgId, request.toNewEmployee(), idempotencyKey));
    }

    @GetMapping
    EmployeePageResponse list(@AuthenticationPrincipal Jwt token,
                              @RequestParam(required = false) @Nullable String limit,
                              @RequestParam(required = false) @Nullable String cursor) {
        var orgId = Organization.of(token);
        return EmployeePageResponse.of(employees.list(orgId, pageSize(limit), Cursor.parse(cursor)));
    }

    @GetMapping("/{id}")
    EmployeeResponse get(@AuthenticationPrincipal Jwt token, @PathVariable String id) {
        var orgId = Organization.of(token);
        return employeeId(id)
                .flatMap(employeeId -> employees.find(orgId, employeeId))
                .map(EmployeeResponse::of)
                .orElseThrow(() -> new ApiProblem(HttpStatus.NOT_FOUND, null, "EMPLOYEE_NOT_FOUND",
                        "There is no employee with this id in your organization."));
    }

    private static int pageSize(@Nullable String limit) {
        if (limit == null) {
            return DEFAULT_PAGE_SIZE;
        }
        if (!PAGE_SIZE.matcher(limit).matches() || Integer.parseInt(limit) > MAX_PAGE_SIZE) {
            throw ApiProblem.badRequest("limit", "INVALID_LIMIT", "limit must be a whole number from 1 to 100.");
        }
        return Integer.parseInt(limit);
    }

    private static Optional<UUID> employeeId(String id) {
        try {
            return Optional.of(UUID.fromString(id));
        } catch (IllegalArgumentException notAUuid) {
            return Optional.empty();
        }
    }
}
