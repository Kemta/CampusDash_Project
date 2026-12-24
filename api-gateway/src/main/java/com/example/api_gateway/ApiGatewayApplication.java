package com.example.api_gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

import java.nio.charset.StandardCharsets;

import javax.crypto.spec.SecretKeySpec;

/**
 * CampusDash API Gateway (port 8080): routes every request to its service, and checks the token first
 * ({@link AuthenticationFilter}).
 */
@SpringBootApplication
public class ApiGatewayApplication {

    /** Must match TokenService.ISSUER in user-service. */
    static final String ISSUER = "campusdash";

    public static void main(String[] args) {
        SpringApplication.run(ApiGatewayApplication.class, args);
    }

    /** Which paths go to which service. A path that matches no route gets 404. */
    @Bean
    RouteLocator routes(RouteLocatorBuilder builder,
                        @Value("${services.user.url}") String user,
                        @Value("${services.restaurant.url}") String restaurant,
                        @Value("${services.order.url}") String order,
                        @Value("${services.payment.url}") String payment,
                        @Value("${services.delivery.url}") String delivery) {
        return builder.routes()
                // each service has its own audit log; /api/admin/audit itself is the one of the orders
                .route("user-audit", r -> r.path("/api/admin/audit/users").uri(user))
                .route("restaurant-audit", r -> r.path("/api/admin/audit/restaurants").uri(restaurant))
                .route("payment-audit", r -> r.path("/api/admin/audit/payments").uri(payment))
                .route("delivery-audit", r -> r.path("/api/admin/audit/locations").uri(delivery))
                .route("user-service", r -> r.path("/api/auth/**", "/api/users/**", "/api/admin/users/**")
                        .uri(user))
                .route("order-service", r -> r.path("/api/cart/**", "/api/orders/**", "/api/admin/audit/**",
                        "/api/admin/orders/**").uri(order))
                .route("delivery-service", r -> r.path("/api/deliveries/**", "/api/locations/**",
                        "/api/notifications/**").uri(delivery))
                .route("restaurant-service", r -> r.path("/api/restaurants/**", "/api/menu/**").uri(restaurant))
                .route("payment-service", r -> r.path("/api/payments/**", "/api/coupons/**",
                        "/api/discount-rules/**").uri(payment))
                .build();
    }

    /** Checks the HS256 signature, the issuer and the expiry time of a token. */
    @Bean
    ReactiveJwtDecoder jwtDecoder(@Value("${campusdash.jwt.secret}") String secret) {
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) {
            throw new IllegalArgumentException("campusdash.jwt.secret must be at least 32 characters");
        }
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
                .withSecretKey(new SecretKeySpec(key, "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        return decoder;
    }
}
