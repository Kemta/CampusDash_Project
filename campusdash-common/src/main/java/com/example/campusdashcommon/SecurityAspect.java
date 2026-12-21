package com.example.campusdashcommon;

import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * SecurityAspect (Requirements 5.2, NFR-02): {@code @Before} every method annotated with {@link RequiresRole}.
 *
 * <p>No valid identity gives {@code 401 MISSING_IDENTITY}; the wrong role gives {@code 403 ROLE_NOT_ALLOWED}.
 * In both cases the method does not run.
 *
 * <p>Order -300: inside ExceptionHandlingAspect (-400), before all other aspects, so a caller without the role
 * cannot use up throttling capacity, trigger retries or open a transaction.
 */
@Aspect
@Component
@Order(-300)
public class SecurityAspect {

    @Before(value = "@annotation(requiresRole)", argNames = "requiresRole")
    public void checkRole(RequiresRole requiresRole) {
        CurrentUser user = currentUser();
        Role[] allowed = requiresRole.value();
        if (!Arrays.asList(allowed).contains(user.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_NOT_ALLOWED", "This action requires role "
                    + Arrays.stream(allowed).map(Enum::name).collect(Collectors.joining(" or ")) + ".");
        }
    }

    private static CurrentUser currentUser() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return CurrentUser.from(attributes.getRequest());
        }
        // Not called from an HTTP request: there is no user, so access is refused.
        throw new ApiException(HttpStatus.UNAUTHORIZED, "MISSING_IDENTITY", "Please log in first.");
    }
}
