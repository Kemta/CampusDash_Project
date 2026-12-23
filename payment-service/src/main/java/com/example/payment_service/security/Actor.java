package com.example.payment_service.security;

import com.example.campusdashcommon.ApiException;

import org.springframework.http.HttpStatus;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The calling user, from the identity headers that the API Gateway (Member 2) sets after checking the JWT.
 * Temporary role check until Member 2's @RequiresRole / SecurityAspect is available.
 */
public record Actor(Long userId, Role role) {

    public static Actor of(Long userId, String roleHeader) {
        try {
            if (userId == null || userId <= 0) {
                throw new IllegalArgumentException("X-User-Id must be positive");
            }
            return new Actor(userId, Role.valueOf(roleHeader.trim().toUpperCase(Locale.ROOT)));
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
}