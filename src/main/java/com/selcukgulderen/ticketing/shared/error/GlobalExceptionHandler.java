package com.selcukgulderen.ticketing.shared.error;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** The one place that turns failures into RFC 9457 problem responses, including security failures. */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Map<ErrorCode, Counter> failures = new EnumMap<>(ErrorCode.class);

    /** Registers every code up front, so a chart shows 0 before the first failure instead of nothing. */
    GlobalExceptionHandler(MeterRegistry metrics) {
        for (ErrorCode code : ErrorCode.values()) {
            failures.put(code, Counter.builder("ticketing.business.failures")
                    .description("Requests refused by a business rule")
                    .tag("code", code.name())
                    .register(metrics));
        }
    }

    @ExceptionHandler
    ProblemDetail onBusinessFailure(BusinessException e) {
        failures.get(e.code()).increment();
        log.atInfo().addKeyValue("code", e.code()).log("Refused: {}", e.getMessage());
        return problem(e.code(), e.getMessage());
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> onNotAuthenticated(AuthenticationException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problem(ErrorCode.UNAUTHENTICATED));
    }

    @ExceptionHandler
    ProblemDetail onAccessDenied(AccessDeniedException e) {
        return problem(ErrorCode.ACCESS_DENIED);
    }

    /** The wait for a row lock or a database connection timed out. Nothing was changed, so trying again is safe. */
    @ExceptionHandler({PessimisticLockingFailureException.class, CannotCreateTransactionException.class})
    ResponseEntity<ProblemDetail> onBusy(RuntimeException e) {
        log.warn("Gave up waiting for the database: {}", NestedExceptionUtils.getMostSpecificCause(e).getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "1")
                .body(problem(ErrorCode.BUSY));
    }

    @ExceptionHandler
    ProblemDetail onUnexpected(Exception e) {
        log.error("Unexpected failure", e);
        return problem(ErrorCode.INTERNAL_ERROR);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new TreeMap<>();
        e.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return validationFailed(errors);
    }

    /** Spring reports it this way when a header or query parameter has rules of its own. */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new TreeMap<>();
        for (ParameterValidationResult result : e.getParameterValidationResults()) {
            String parameter = result.getMethodParameter().getParameterName();
            for (MessageSourceResolvable error : result.getResolvableErrors()) {
                String name = error instanceof FieldError field ? field.getField() : parameter;
                errors.putIfAbsent(name, error.getDefaultMessage());
            }
        }
        return validationFailed(errors);
    }

    /** Everything else that Spring MVC refuses, such as broken JSON, a missing header or an unknown path. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(e, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            HttpStatus known = HttpStatus.resolve(status.value());
            problem.setProperty("code", known == null || known == HttpStatus.BAD_REQUEST
                    ? ErrorCode.INVALID_REQUEST.name() : known.name());
        }
        return response;
    }

    private static ResponseEntity<Object> validationFailed(Map<String, String> errors) {
        ProblemDetail problem = problem(ErrorCode.VALIDATION_FAILED);
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(problem);
    }

    private static ProblemDetail problem(ErrorCode code) {
        return problem(code, code.meaning());
    }

    private static ProblemDetail problem(ErrorCode code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setProperty("code", code.name());
        return problem;
    }
}
