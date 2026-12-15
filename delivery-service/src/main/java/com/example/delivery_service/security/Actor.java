package com.example.delivery_service.security;

import com.example.campusdashcommon.ApiException;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The calling user, read from the identity headers that the API Gateway (Member 2) sets after checking the JWT.
 * Same headers as order-service's {@code Actor}. {@link #requireRole} is the temporary role check until Member 2's
 * {@code @RequiresRole} / SecurityAspect is available (see docs/INTEGRATION-CONTRACTS.md).
 *
 * @param restaurantId the restaurant of a RESTAURANT_STAFF user (X-Restaurant-Id), otherwise {@code null}
 */
public record Actor(Long userId, Role role, Long restaurantId) {

    public static Actor from(HttpServletRequest request) {
        try {
            long userId = Long.parseLong(request.getHeader("X-User-Id").trim());
            Role role = Role.valueOf(request.getHeader("X-Role").trim().toUpperCase(Locale.ROOT));
            String restaurantHeader = request.getHeader("X-Restaurant-Id");
            Long restaurantId = role == Role.RESTAURANT_STAFF && restaurantHeader != null
                    ? Long.valueOf(restaurantHeader.trim())
                    : null;
            if (userId <= 0) {
                throw new IllegalArgumentException("X-User-Id must be positive");
            }
            return new Actor(userId, role, restaurantId);
        } catch (RuntimeException missingOrInvalid) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "MISSING_IDENTITY",
                    "Valid identity headers are required: X-User-Id (positive number) and X-Role "
                            + "(CUSTOMER, RESTAURANT_STAFF, COURIER or ADMIN).");
        }
    }

    public void requireRole(Role... allowed) {
        if (Arrays.stream(allowed).noneMatch(candidate -> candidate == role)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_NOT_ALLOWED", "This action requires role "
                    + Arrays.stream(allowed).map(Enum::name).collect(Collectors.joining(" or ")) + ".");
        }
    }
}
