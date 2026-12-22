package com.example.campusdashcommon;

import feign.FeignException;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * ExceptionHandlingAspect (Requirements 5.2, NFR-05): {@code @AfterThrowing} on all controllers.
 *
 * <p>For every exception leaving a {@code @RestController} method it
 * <ol>
 *   <li>translates a failed call to another CampusDash service (Feign) into an {@link ApiException}, so the
 *       client gets a clear error instead of an opaque 500: no answer, 5xx or 429 becomes
 *       {@code 503 SERVICE_UNAVAILABLE}; a 4xx rejection keeps its status as {@code UPSTREAM_REJECTED} with the
 *       other service's message;</li>
 *   <li>logs the failure once with the controller method and resulting status (WARN for 4xx, ERROR for 5xx).</li>
 * </ol>
 * The response body is then written by {@link GlobalExceptionHandler}.
 *
 * <p>Order -400: the outermost CampusDash aspect, so it also sees exceptions thrown by the other aspects. (Not
 * {@code Ordered.HIGHEST_PRECEDENCE}: that would run before Spring's ExposeInvocationInterceptor and fail.)
 */
@Aspect
@Component
@Order(-400)
public class ExceptionHandlingAspect {

    private static final Logger log = LoggerFactory.getLogger(ExceptionHandlingAspect.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @AfterThrowing(pointcut = "within(@org.springframework.web.bind.annotation.RestController *)", throwing = "ex")
    public void handleControllerException(JoinPoint joinPoint, Throwable ex) {
        Throwable result = ex instanceof FeignException feign ? translate(feign) : ex;
        HttpStatusCode status = GlobalExceptionHandler.statusOf(result);
        String where = joinPoint.getSignature().toShortString();
        if (status.is5xxServerError()) {
            log.error("{} failed -> HTTP {}: {}", where, status.value(), result.toString());
        } else {
            log.warn("{} rejected -> HTTP {}: {}", where, status.value(), result.toString());
        }
        if (result != ex) {
            throw (ApiException) result; // thrown from @AfterThrowing, it replaces the original exception
        }
    }

    static ApiException translate(FeignException ex) {
        int remoteStatus = ex.status();
        if (remoteStatus < 400 || remoteStatus >= 500 || remoteStatus == 429) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                    "A required CampusDash service is unavailable. Please try again shortly.", ex);
        }
        String remoteMessage = remoteMessage(ex);
        HttpStatus status = HttpStatus.resolve(remoteStatus);
        return new ApiException(status != null ? status : HttpStatus.BAD_GATEWAY, "UPSTREAM_REJECTED",
                "Another CampusDash service rejected the request (HTTP " + remoteStatus + ")"
                        + (remoteMessage == null ? "." : ": " + remoteMessage), ex);
    }

    /** The {@code message} field of the other service's JSON error body, if there is one. */
    private static String remoteMessage(FeignException ex) {
        try {
            JsonNode message = JSON.readTree(ex.contentUTF8()).get("message");
            return message != null && message.isString() && !message.asString().isBlank() ? message.asString() : null;
        } catch (RuntimeException notJson) {
            return null;
        }
    }
}
