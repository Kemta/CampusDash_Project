package com.example.campusdashcommon;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Only users with one of the listed roles may run the method; {@link SecurityAspect} checks it.
 * <pre>
 * &#64;RequiresRole(Role.ADMIN)
 * &#64;RequiresRole({Role.COURIER, Role.ADMIN})
 * </pre>
 * Put it on a public method of a Spring bean. A call from another method of the same class
 * ({@code this.method()}) skips the Spring proxy, so it is not checked.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresRole {

    Role[] value();
}
