package com.example.campusdashcommon;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * LoggingAspect (Requirements 5.2): logs entry with parameters, exit with the result, and exceptions of all
 * service-layer methods. {@link LogFormatter} hides passwords and tokens.
 *
 * <p>The pointcut selects CampusDash classes annotated with {@code @Service}, not a name pattern, so a class
 * cannot match by accident because of its name or package.
 *
 * <p>Order -250: after SecurityAspect (-300), before throttling, retry and transaction, so one call is logged
 * once even when it is retried, and the exit is logged after the commit.
 */
@Aspect
@Component
@Order(-250)
public class LoggingAspect {

    private static final Logger log = LoggerFactory.getLogger(LoggingAspect.class);

    @Pointcut("within(com.example..*) && within(@org.springframework.stereotype.Service *)")
    public void serviceMethods() {
    }

    @Before("serviceMethods()")
    public void logEntry(JoinPoint joinPoint) {
        if (log.isInfoEnabled()) {
            log.info("--> {}({})", name(joinPoint),
                    LogFormatter.arguments(signature(joinPoint).getParameterNames(), joinPoint.getArgs()));
        }
    }

    @AfterReturning(pointcut = "serviceMethods()", returning = "result", argNames = "joinPoint,result")
    public void logExit(JoinPoint joinPoint, Object result) {
        if (log.isInfoEnabled()) {
            MethodSignature signature = signature(joinPoint);
            String shown = signature.getReturnType() == void.class ? "done"
                    : LogFormatter.value(result instanceof CharSequence ? signature.getName() : null, result);
            log.info("<-- {}: {}", name(joinPoint), shown);
        }
    }

    @AfterThrowing(pointcut = "serviceMethods()", throwing = "failure", argNames = "joinPoint,failure")
    public void logFailure(JoinPoint joinPoint, Throwable failure) {
        log.warn("<-- {} failed: {}: {}", name(joinPoint), failure.getClass().getSimpleName(),
                LogFormatter.text(failure.getMessage()));
    }

    private static MethodSignature signature(JoinPoint joinPoint) {
        return (MethodSignature) joinPoint.getSignature();
    }

    private static String name(JoinPoint joinPoint) {
        MethodSignature signature = signature(joinPoint);
        return signature.getDeclaringType().getSimpleName() + "." + signature.getName();
    }
}
