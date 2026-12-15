package com.example.campusdashcommon;

import com.fasterxml.jackson.annotation.JsonInclude;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

import java.time.Instant;
import java.util.List;

/**
 * The single error body of every CampusDash service (NFR-05):
 * <pre>
 * {"timestamp":"...","status":409,"error":"Conflict","code":"DELIVERY_ALREADY_ASSIGNED",
 *  "message":"...","path":"/api/deliveries/7/accept","fieldErrors":[...]}   // fieldErrors only for validation
 * </pre>
 */
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldError> fieldErrors
) {

    public static ApiError of(HttpStatusCode status, String code, String message, String path,
                              List<FieldError> fieldErrors) {
        HttpStatus known = HttpStatus.resolve(status.value());
        String error = known != null ? known.getReasonPhrase() : String.valueOf(status.value());
        return new ApiError(Instant.now(), status.value(), error, code, message, path, fieldErrors);
    }

    /** One invalid field or parameter of a request. */
    public record FieldError(String field, String message) {
    }
}
