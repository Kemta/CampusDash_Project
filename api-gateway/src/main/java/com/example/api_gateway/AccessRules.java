package com.example.api_gateway;

import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.util.List;

/** Which paths need no token, and which are only for calls between services. */
final class AccessRules {

    /** Reachable without a token: registering and logging in. */
    private static final List<PathPattern> PUBLIC = List.of(pattern("/api/auth/**"));

    /**
     * Endpoints that services call on each other. The gateway answers 404, so outside clients cannot, for example,
     * create a delivery or a notification, or refund a payment.
     */
    private static final List<Rule> INTERNAL = List.of(
            new Rule(null, pattern("/api/internal/**")),
            new Rule(HttpMethod.POST, pattern("/api/deliveries")),
            new Rule(HttpMethod.GET, pattern("/api/deliveries/order/**")),
            new Rule(HttpMethod.POST, pattern("/api/notifications")),
            new Rule(HttpMethod.POST, pattern("/api/menu/validate")),
            new Rule(HttpMethod.POST, pattern("/api/payments")),
            new Rule(HttpMethod.POST, pattern("/api/payments/quote")),
            new Rule(HttpMethod.POST, pattern("/api/payments/{orderId}/refund")));

    private AccessRules() {
    }

    static boolean isPublic(String path) {
        PathContainer container = container(path);
        return PUBLIC.stream().anyMatch(pattern -> pattern.matches(container));
    }

    static boolean isInternal(HttpMethod method, String path) {
        PathContainer container = container(path);
        HttpMethod effective = HttpMethod.HEAD.equals(method) ? HttpMethod.GET : method; // Spring answers HEAD like GET
        return INTERNAL.stream().anyMatch(rule ->
                (rule.method() == null || rule.method().equals(effective)) && rule.pattern().matches(container));
    }

    /** "/api/deliveries/" is treated like "/api/deliveries", so a trailing slash cannot get around a rule. */
    private static PathContainer container(String path) {
        String trimmed = path.length() > 1 && path.endsWith("/") ? path.replaceAll("/+$", "") : path;
        return PathContainer.parsePath(trimmed.isEmpty() ? "/" : trimmed);
    }

    private static PathPattern pattern(String pattern) {
        return PathPatternParser.defaultInstance.parse(pattern);
    }

    private record Rule(HttpMethod method, PathPattern pattern) {
    }
}
