package com.example.api_gateway;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Optional;
import java.util.Set;

/** The user in a valid token, as forwarded to the services in the X-User-Id, X-Role and X-Restaurant-Id headers. */
record Identity(long userId, String role, Long restaurantId) {

    static final String USER_ID_HEADER = "X-User-Id";
    static final String ROLE_HEADER = "X-Role";
    static final String RESTAURANT_ID_HEADER = "X-Restaurant-Id";

    private static final Set<String> ROLES = Set.of("CUSTOMER", "RESTAURANT_STAFF", "COURIER", "ADMIN");

    /** Empty when the token is correctly signed but its content is not a CampusDash user. */
    static Optional<Identity> from(Jwt jwt) {
        try {
            long userId = Long.parseLong(jwt.getSubject());
            Object role = jwt.getClaims().get("role");
            if (userId <= 0 || role == null || !ROLES.contains(role.toString())) {
                return Optional.empty();
            }
            Object restaurant = jwt.getClaims().get("restaurantId");
            Long restaurantId = "RESTAURANT_STAFF".equals(role.toString()) && restaurant != null
                    ? Long.valueOf(restaurant.toString()) : null;
            return Optional.of(new Identity(userId, role.toString(), restaurantId));
        } catch (RuntimeException invalidContent) {
            return Optional.empty();
        }
    }
}
