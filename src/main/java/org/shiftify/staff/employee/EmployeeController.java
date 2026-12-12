package org.shiftify.staff.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/v1/employees")
class EmployeeController {
    private final EmployeeService employees;

    EmployeeController(EmployeeService employees) {
        this.employees = employees;
    }

    @PostMapping
    ResponseEntity<EmployeeService.CreatedEmployee> create(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateEmployee input) {
        if (!(jwt.getClaims().get("org_id") instanceof String orgId) || orgId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The access token must identify an organization.");
        }
        if (idempotencyKey != null && !idempotencyKey.matches("[!-~]{1,128}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must contain 1 to 128 visible ASCII characters.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(employees.create(orgId, idempotencyKey, input));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidEmployee(MethodArgumentNotValidException error) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The employee request failed validation.");
        var field = error.getBindingResult().getFieldError();
        if (field != null) {
            problem.setProperty("field", field.getField());
            problem.setProperty("code", switch (field.getField()) {
                case "name" -> "NotBlank".equals(field.getCode()) ? "NAME_REQUIRED" : "INVALID_NAME";
                case "email" -> "INVALID_EMAIL";
                case "contractHoursPerWeek" -> "HOURS_OUT_OF_RANGE";
                case "departmentIds", "skillIds" -> "ASSIGNMENTS_NOT_SUPPORTED";
                default -> "INVALID_VALUE";
            });
            if ("departmentIds".equals(field.getField()) || "skillIds".equals(field.getField())) {
                problem.setDetail("Department and skill lists must be empty until their directories are available.");
            }
        }
        return problem;
    }

    @ExceptionHandler(CannotCreateTransactionException.class)
    ProblemDetail databaseUnavailable() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Employee storage is unavailable.");
    }

    @ExceptionHandler(DataAccessException.class)
    ProblemDetail databaseError() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "The employee could not be stored.");
    }

    record CreateEmployee(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull @Pattern(regexp = "admin|manager|employee") String role,
            @NotNull @Pattern(regexp = "intern|junior|mid|senior") String seniority,
            @NotNull @DecimalMin(value = "0", inclusive = false) @DecimalMax("80") BigDecimal contractHoursPerWeek,
            @Size(max = 0) List<UUID> departmentIds,
            @Size(max = 0) List<UUID> skillIds) {
        CreateEmployee {
            name = name == null ? null : name.strip();
            email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
            departmentIds = departmentIds == null ? List.of() : departmentIds;
            skillIds = skillIds == null ? List.of() : skillIds;
        }
    }
}
