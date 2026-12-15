package com.example.campusdashcommon;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks the place-order method that {@link ThrottlingAspect} protects (Requirements 5.2).
 *
 * <p>{@link #key()} is a SpEL expression giving the restaurant id. It can use arguments by name
 * ({@code #request.restaurantId}) or position ({@code #p0}) and Spring beans ({@code @cartService.restaurantOf(#p0)}).
 * A {@code null} result means the call is not throttled.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Throttled {

    String key();
}
