package com.example.api_gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.util.concurrent.TimeoutException;

/**
 * Failures in the gateway itself, in the same format as the services' errors (NFR-03, NFR-05): a service that is down
 * gives a clear 503 instead of a bare 500. Order -2: before Spring Boot's own handler (-1).
 */
@Component
@Order(-2)
class GatewayExceptionHandler implements WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayExceptionHandler.class);

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable failure) {
        if (exchange.getResponse().isCommitted()) {
            return Mono.error(failure);
        }
        HttpStatus status = statusOf(failure);
        String where = exchange.getRequest().getMethod() + " " + exchange.getRequest().getPath().value();
        if (status.is5xxServerError()) {
            log.error("{} failed -> HTTP {}: {}", where, status.value(), failure.toString());
        }
        return switch (status) {
            case NOT_FOUND -> GatewayErrors.write(exchange, status, "NOT_FOUND", "This endpoint does not exist.");
            case SERVICE_UNAVAILABLE, GATEWAY_TIMEOUT -> GatewayErrors.write(exchange, HttpStatus.SERVICE_UNAVAILABLE,
                    "SERVICE_UNAVAILABLE", "This part of CampusDash is temporarily unavailable. Please try again shortly.");
            case INTERNAL_SERVER_ERROR -> GatewayErrors.write(exchange, status, "INTERNAL_ERROR",
                    "An unexpected error occurred. Please try again later.");
            default -> GatewayErrors.write(exchange, status, status.name(), status.getReasonPhrase() + ".");
        };
    }

    private static HttpStatus statusOf(Throwable failure) {
        if (failure instanceof ResponseStatusException known) {
            HttpStatus status = HttpStatus.resolve(known.getStatusCode().value());
            return status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status;
        }
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof IOException || cause instanceof TimeoutException) {
                return HttpStatus.SERVICE_UNAVAILABLE;
            }
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }
}
