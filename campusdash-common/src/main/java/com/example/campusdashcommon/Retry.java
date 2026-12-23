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

    /**
     * Optional SpEL condition on {@code #result}: when it is true the call is also retried, although it did not
     * throw, e.g. a declined payment (UC-04, alternative 4a). After the last attempt the result is returned as it is.
     * Only use it for calls that are safe to repeat.
     */
    String whenResult() default "";
}
