package com.example.campusdashcommon;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Locale;

/**
 * The user who sent the request. The API Gateway checks the JWT and passes the user on in these headers.
 * A service must only trust them for requests that came through the gateway.
 *
 * @param restaurantId the restaurant of a RESTAURANT_STAFF user, otherwise {@code null}
 */
public record CurrentUser(Long userId, Role role, Long restaurantId) {

    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String ROLE_HEADER = "X-Role";
    public static final String RESTAURANT_ID_HEADER = "X-Restaurant-Id";

    /** @throws ApiException 401 when the headers are missing or invalid */
    public static CurrentUser from(HttpServletRequest request) {
        try {
            Long userId = positive(request.getHeader(USER_ID_HEADER));
            Role role = Role.valueOf(request.getHeader(ROLE_HEADER).trim().toUpperCase(Locale.ROOT));
            String restaurant = request.getHeader(RESTAURANT_ID_HEADER);
            Long restaurantId = role == Role.RESTAURANT_STAFF && restaurant != null ? positive(restaurant) : null;
            return new CurrentUser(userId, role, restaurantId);
        } catch (IllegalArgumentException | NullPointerException missingOrInvalid) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "MISSING_IDENTITY", "Please log in first.");
        }
    }

    /**
     * The user of the HTTP request being handled.
     *
     * @throws ApiException 401 outside an HTTP request, or when the headers are missing or invalid
     */
    public static CurrentUser current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return from(attributes.getRequest());
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "MISSING_IDENTITY", "Please log in first.");
    }

    private static Long positive(String header) {
        long id = Long.parseLong(header.trim());
        if (id <= 0) {
            throw new IllegalArgumentException("id must be positive");
        }
        return id;
    }
}
