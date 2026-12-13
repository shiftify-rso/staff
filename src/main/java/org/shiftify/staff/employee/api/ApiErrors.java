package org.shiftify.staff.employee.api;

import org.jspecify.annotations.Nullable;
import org.shiftify.staff.employee.application.IdempotencyKeyReused;
import org.shiftify.staff.employee.application.UnknownCursor;
import org.shiftify.staff.employee.domain.EmailTaken;
import org.shiftify.staff.employee.domain.InvalidEmployee;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Locale;

/** Maps errors to problem+json; {@code field} uses the API's own (snake_case) names. */
@RestControllerAdvice
class ApiErrors extends ResponseEntityExceptionHandler {

    static ProblemDetail problem(HttpStatus status, @Nullable String field, @Nullable String code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        if (field != null) {
            problem.setProperty("field", field);
        }
        if (code != null) {
            problem.setProperty("code", code);
        }
        return problem;
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> apiProblem(ApiProblem error) {
        return ResponseEntity.of(error.problem()).build();
    }

    @ExceptionHandler
    ProblemDetail invalidEmployee(InvalidEmployee error) {
        var detail = switch (error.violation()) {
            case NAME_REQUIRED -> "Name is required.";
            case NAME_TOO_LONG -> "Name must be at most 200 characters.";
            case INVALID_EMAIL -> "Email must be a valid address of at most 254 characters.";
            case INVALID_ROLE -> "Role must be admin, manager or employee.";
            case INVALID_SENIORITY -> "Seniority must be intern, junior, mid or senior.";
            case HOURS_OUT_OF_RANGE -> "Contract hours per week must be greater than 0 and at most 80.";
            case ASSIGNMENTS_NOT_SUPPORTED -> "Departments and skills can't be assigned until staff serves them.";
        };
        return problem(HttpStatus.BAD_REQUEST, error.field().name().toLowerCase(Locale.ROOT),
                error.violation().name(), detail);
    }

    @ExceptionHandler
    ProblemDetail emailTaken(EmailTaken error) {
        return problem(HttpStatus.CONFLICT, "email", "EMAIL_TAKEN", error.getMessage());
    }

    @ExceptionHandler
    ProblemDetail idempotencyKeyReused(IdempotencyKeyReused error) {
        return problem(HttpStatus.CONFLICT, null, "IDEMPOTENCY_KEY_REUSED", error.getMessage());
    }

    @ExceptionHandler
    ProblemDetail unknownCursor(UnknownCursor error) {
        return problem(HttpStatus.BAD_REQUEST, "cursor", "INVALID_CURSOR", error.getMessage());
    }

    @ExceptionHandler({CannotCreateTransactionException.class, DataAccessResourceFailureException.class})
    ProblemDetail storageUnavailable() {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, null, null, "Employee storage is unavailable. Try again shortly.");
    }

    @ExceptionHandler
    ProblemDetail storageFailed(DataAccessException error) {
        logger.error("Employee storage failed", error);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, null, null, "The employee storage failed.");
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException error, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var problem = problem(HttpStatus.BAD_REQUEST, null, "MALFORMED_REQUEST",
                "The request body is not a valid JSON employee.");
        return handleExceptionInternal(error, problem, headers, status, request);
    }
}
