package com.example.order_service.service;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Set;

public record Actor(
        Long userId,
        String role,
        Long restaurantId
) {

    private static final Set<String> ROLES = Set.of(
            "CUSTOMER",
            "RESTAURANT_STAFF",
            "COURIER",
            "ADMIN"
    );

    public static Actor from(HttpServletRequest request) {

        try {

            Long userId = Long.parseLong(
                    request.getHeader("X-User-Id")
            );

            String role = request.getHeader("X-Role");

            if (role == null || userId <= 0) {
                throw new IllegalArgumentException();
            }

            role = role.toUpperCase(Locale.ROOT);

            if (!ROLES.contains(role)) {
                throw new IllegalArgumentException();
            }

            String restaurantHeader =
                    request.getHeader("X-Restaurant-Id");

            Long restaurantId = restaurantHeader == null
                    ? null
                    : Long.parseLong(restaurantHeader);

            if (restaurantId != null && restaurantId <= 0) {
                throw new IllegalArgumentException();
            }

            return new Actor(userId, role, restaurantId);

        } catch (IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Valid development identity headers required"
            );
        }
    }

    public void require(String requiredRole) {

        if (!requiredRole.equals(role)) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Required role: " + requiredRole
            );
        }
    }
}
