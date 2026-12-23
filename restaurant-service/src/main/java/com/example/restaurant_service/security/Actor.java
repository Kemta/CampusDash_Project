package com.example.restaurant_service.security;

import com.example.campusdashcommon.ApiException;

import org.springframework.http.HttpStatus;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The calling user, from the identity headers that the API Gateway (Member 2) sets after checking the JWT.
 * Temporary role check until Member 2's @RequiresRole / SecurityAspect is available.
 *
 * @param restaurantId the restaurant of a RESTAURANT_STAFF user (X-Restaurant-Id), otherwise null
 */
public record Actor(Long userId, Role role, Long restaurantId) {

    public static Actor of(Long userId, String roleHeader, Long restaurantId) {
        try {
            if (userId == null || userId <= 0) {
                throw new IllegalArgumentException("X-User-Id must be positive");
            }
            Role role = Role.valueOf(roleHeader.trim().toUpperCase(Locale.ROOT));
            return new Actor(userId, role, role == Role.RESTAURANT_STAFF ? restaurantId : null);
        } catch (RuntimeException invalid) {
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

    /** The admin, or the staff member of this restaurant. */
    public void requireManagerOf(Long targetRestaurantId) {
        if (role == Role.ADMIN) {
            return;
        }
        if (role == Role.RESTAURANT_STAFF && targetRestaurantId != null
                && targetRestaurantId.equals(restaurantId)) {
            return;
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_NOT_ALLOWED",
                "Only the admin or the staff of this restaurant may do this.");
    }
}