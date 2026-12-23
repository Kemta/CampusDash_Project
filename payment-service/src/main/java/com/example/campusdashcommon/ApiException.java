package com.example.campusdashcommon;

import org.springframework.http.HttpStatus;

/**
 * An error a CampusDash service returns on purpose, e.g. {@code 409 DELIVERY_ALREADY_ASSIGNED}.
 * {@link GlobalExceptionHandler} turns it into an {@link ApiError} with this status, code and message.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    public ApiException(HttpStatus status, String code, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    /** Stable, machine-readable error code. */
    public String getCode() {
        return code;
    }
}
