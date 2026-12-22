package com.example.api_gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Runs for every routed request (FR-05, NFR-02):
 * <ol>
 *   <li>internal service-to-service endpoints get {@code 404};</li>
 *   <li>identity headers sent by the client are removed, so nobody can pretend to be another user;</li>
 *   <li>except for /api/auth/**, a valid token is required: missing gives {@code 401 MISSING_TOKEN}, a wrong
 *       signature, wrong issuer or expired token gives {@code 401 INVALID_TOKEN};</li>
 *   <li>the user from the token is forwarded in X-User-Id, X-Role and X-Restaurant-Id.</li>
 * </ol>
 * The services trust these headers, so they must only be reachable through the gateway.
 */
@Component
public class AuthenticationFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(AuthenticationFilter.class);
    private static final List<String> IDENTITY_HEADERS =
            List.of(Identity.USER_ID_HEADER, Identity.ROLE_HEADER, Identity.RESTAURANT_ID_HEADER);
    private static final String BEARER = "Bearer ";

    private final ReactiveJwtDecoder decoder;

    public AuthenticationFilter(ReactiveJwtDecoder decoder) {
        this.decoder = decoder;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().pathWithinApplication().value();

        if (AccessRules.isInternal(request.getMethod(), path)) {
            log.warn("Blocked internal endpoint {} {}", request.getMethod(), path);
            return error(exchange, HttpStatus.NOT_FOUND, "NOT_FOUND", "This endpoint does not exist.");
        }

        ServerHttpRequest.Builder forwarded = request.mutate()
                .headers(headers -> IDENTITY_HEADERS.forEach(headers::remove));
        if (AccessRules.isPublic(path)) {
            return chain.filter(exchange.mutate().request(forwarded.build()).build());
        }

        String authorization = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER, 0, BEARER.length())
                || authorization.substring(BEARER.length()).isBlank()) {
            return error(exchange, HttpStatus.UNAUTHORIZED, "MISSING_TOKEN",
                    "Please log in first and send the token as 'Authorization: Bearer <token>'.");
        }

        return decoder.decode(authorization.substring(BEARER.length()).trim())
                .map(Identity::from)
                .onErrorResume(JwtException.class, invalid -> {
                    log.warn("Rejected token for {} {}: {}", request.getMethod(), path, invalid.getMessage());
                    return Mono.just(Optional.empty());
                })
                .flatMap(identity -> {
                    if (identity.isEmpty()) {
                        return error(exchange, HttpStatus.UNAUTHORIZED, "INVALID_TOKEN",
                                "The token is invalid or has expired. Please log in again.");
                    }
                    Identity user = identity.get();
                    forwarded.headers(headers -> {
                        headers.set(Identity.USER_ID_HEADER, Long.toString(user.userId()));
                        headers.set(Identity.ROLE_HEADER, user.role());
                        if (user.restaurantId() != null) {
                            headers.set(Identity.RESTAURANT_ID_HEADER, user.restaurantId().toString());
                        }
                    });
                    log.info("{} {} by user {} ({})", request.getMethod(), path, user.userId(), user.role());
                    return chain.filter(exchange.mutate().request(forwarded.build()).build());
                });
    }

    /** Before the other gateway filters, so nothing is forwarded before the check. */
    @Override
    public int getOrder() {
        return -100;
    }

    /** The same JSON shape as the services' ApiError. */
    private static Mono<Void> error(ServerWebExchange exchange, HttpStatus status, String code, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"timestamp\":\"" + Instant.now() + "\",\"status\":" + status.value()
                + ",\"error\":\"" + status.getReasonPhrase() + "\",\"code\":\"" + code
                + "\",\"message\":\"" + json(message)
                + "\",\"path\":\"" + json(exchange.getRequest().getPath().value()) + "\"}";
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8))));
    }

    private static String json(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c == '"' || c == '\\') {
                out.append('\\').append(c);
            } else if (c < 0x20) {
                out.append(String.format("\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
