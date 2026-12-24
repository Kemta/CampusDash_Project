package com.example.campusdashcommon;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * An admin or other sensitive action that {@link AuditAspect} records with who, when, and the old and new values
 * (NFR-07, FR-32). The record is stored by the service's own {@link AuditRecordStore}.
 *
 * <p>Put {@link Atomic} on the method too, so the change and its audit record are saved together or not at all.
 * {@link #id()}, {@link #before()} and {@link #after()} are SpEL expressions; they can use the arguments by name
 * ({@code #id}), Spring beans ({@code @restaurantRepository}) and, except in {@code before}, the {@code #result}.
 * Records are written field by field, and values such as passwords are hidden.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditedAction {

    /** What was done, e.g. {@code USER_ROLE_CHANGED}. */
    String action();

    /** What it was done to, e.g. {@code USER}. */
    String target();

    /** The id of the target. */
    String id();

    /** The old value; empty for something new. */
    String before() default "";

    /** The new value; empty for something deleted. */
    String after() default "#result";
}
