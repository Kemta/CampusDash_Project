package com.example.campusdashcommon;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import tools.jackson.core.JacksonException;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The {@code @ControllerAdvice} half of the exception-handling concern (NFR-05): every exception that leaves a
 * controller is answered with the same {@link ApiError} body. Internal details (stack traces, SQL, class names)
 * are logged, never sent to the client.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> invalidBody(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<ApiError.FieldError> fields = new ArrayList<>();
        ex.getBindingResult().getFieldErrors().forEach(error ->
                fields.add(new ApiError.FieldError(error.getField(), error.getDefaultMessage())));
        return respond(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "The request contains invalid fields.",
                request, fields);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiError> invalidParameters(HandlerMethodValidationException ex,
                                                      HttpServletRequest request) {
        List<ApiError.FieldError> fields = new ArrayList<>();
        ex.getParameterValidationResults().forEach(result -> result.getResolvableErrors().forEach(error ->
                fields.add(new ApiError.FieldError(result.getMethodParameter().getParameterName(),
                        error.getDefaultMessage()))));
        return respond(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "The request contains invalid parameters.",
                request, fields);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> unreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
        String message = "The request body is missing or is not valid JSON.";
        if (ex.getCause() instanceof JacksonException jackson && !jackson.getPath().isEmpty()) {
            String field = jackson.getPath().stream()
                    .map(ref -> ref.getPropertyName() != null ? ref.getPropertyName() : "[" + ref.getIndex() + "]")
                    .collect(Collectors.joining("."));
            message = "Field '" + field + "' has an invalid value.";
        }
        return respond(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", message, request, List.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> invalidParameter(MethodArgumentTypeMismatchException ex,
                                                     HttpServletRequest request) {
        String message = "Parameter '" + ex.getName() + "' has an invalid value '" + ex.getValue() + "'.";
        return respond(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", message, request, List.of());
    }

    /**
     * Everything else: {@link ApiException}s, Spring MVC errors that carry their own status (404 unknown endpoint,
     * 405, missing parameter, {@code ResponseStatusException}...), database conflicts and unexpected failures.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> any(Exception ex, HttpServletRequest request) {
        HttpStatusCode status = statusOf(ex);
        if (ex instanceof ApiException api) {
            return respond(status, api.getCode(), api.getMessage(), request, List.of());
        }
        if (ex instanceof ErrorResponse errorResponse) {
            String detail = errorResponse.getBody().getDetail();
            return respond(status, codeOf(status), detail != null ? detail : reasonOf(status), request, List.of());
        }
        if (status.value() == HttpStatus.CONFLICT.value()) {
            return respond(status, "CONFLICT",
                    "The request conflicts with the current data (for example a duplicate name). "
                            + "Reload and try again.", request, List.of());
        }
        log.error("Unexpected error for {} {}", request.getMethod(), request.getRequestURI(), ex);
        return respond(status, "INTERNAL_ERROR", "An unexpected error occurred. Please try again later.",
                request, List.of());
    }

    /** The HTTP status the client receives for an exception; also used by {@link ExceptionHandlingAspect}. */
    static HttpStatusCode statusOf(Throwable ex) {
        if (ex instanceof ApiException api) {
            return api.getStatus();
        }
        if (ex instanceof ErrorResponse errorResponse) {
            return errorResponse.getStatusCode();
        }
        if (ex instanceof OptimisticLockingFailureException || ex instanceof DataIntegrityViolationException) {
            return HttpStatus.CONFLICT;
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private static ResponseEntity<ApiError> respond(HttpStatusCode status, String code, String message,
                                                    HttpServletRequest request, List<ApiError.FieldError> fields) {
        return ResponseEntity.status(status)
                .body(ApiError.of(status, code, message, request.getRequestURI(), fields));
    }

    private static String codeOf(HttpStatusCode status) {
        HttpStatus known = HttpStatus.resolve(status.value());
        return known != null ? known.name() : "HTTP_" + status.value();
    }

    private static String reasonOf(HttpStatusCode status) {
        HttpStatus known = HttpStatus.resolve(status.value());
        return known != null ? known.getReasonPhrase() + "." : "Request failed.";
    }
}
