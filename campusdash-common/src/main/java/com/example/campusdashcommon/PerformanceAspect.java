package com.example.campusdashcommon;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * PerformanceAspect (Requirements 5.2, NFR-01): @Around on all controller and service methods.
 * Measures the execution time and flags slow calls (at least campusdash.performance.slow-threshold-ms,
 * default 1000 ms) with a WARN in the log.
 *
 * <p>Order -350: it times everything inside it (security, throttling, retry, transaction), and it still
 * sits inside ExceptionHandlingAspect (-400).
 */
@Aspect
@Component
@Order(-350)
public class PerformanceAspect {

    private static final Logger log = LoggerFactory.getLogger(PerformanceAspect.class);

    @Value("${campusdash.performance.slow-threshold-ms:1000}")
    private long slowThresholdMs;

    @Around("within(com.example..*) && (within(@org.springframework.web.bind.annotation.RestController *)"
            + " || within(@org.springframework.stereotype.Service *))")
    public Object measure(ProceedingJoinPoint joinPoint) throws Throwable {

        long start = System.nanoTime();

        try {
            return joinPoint.proceed();
        } finally {
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;

            if (elapsedMs >= slowThresholdMs) {
                log.warn("SLOW CALL {} took {} ms (limit {} ms)",
                        joinPoint.getSignature().toShortString(), elapsedMs, slowThresholdMs);
            } else {
                log.debug("{} took {} ms",
                        joinPoint.getSignature().toShortString(), elapsedMs);
            }
        }
    }
}