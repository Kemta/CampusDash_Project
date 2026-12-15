package com.example.campusdashcommon;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a payment or inter-service call that {@link RetryAspect} retries a limited number of times (NFR-03).
 * Put it on a Spring bean method that makes the remote call (not on the Feign interface) and keep Feign's own
 * retryer disabled (the Spring Cloud default), so a call is never retried twice.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Retry {
}
