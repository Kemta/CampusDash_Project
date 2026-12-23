package com.example.campusdashcommon;

import feign.FeignException;
import feign.RetryableException;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponse;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

/**
 * RetryAspect (Requirements 5.2, NFR-03): {@code @Around} on methods annotated with {@link Retry}.
 *
 * <p>A transient failure (I/O error, timeout, HTTP 429/502/503/504) is retried with exponential backoff, by
 * default 3 attempts in total, waiting 500 ms and then 1 s. A client error (any other 4xx) anywhere in the cause
 * chain is never retried. When the last attempt fails, an {@link ApiException} or {@code ResponseStatusException}
 * is rethrown unchanged and anything else becomes {@code 503 SERVICE_UNAVAILABLE}.
 *
 * <p>Order -100: inside ThrottlingAspect (-200) and outside TransactionAspect (0), so every attempt runs in its
 * own transaction.
 */
@Aspect
@Component
@Order(-100)
public class RetryAspect {

    private static final Logger log = LoggerFactory.getLogger(RetryAspect.class);

    private static final SpelExpressionParser PARSER = new SpelExpressionParser();

    private final int maxAttempts;
    private final long initialBackoffMillis;
    private final double multiplier;

    public RetryAspect(@Value("${campusdash.retry.max-attempts:3}") int maxAttempts,
                       @Value("${campusdash.retry.initial-backoff:500ms}") Duration initialBackoff,
                       @Value("${campusdash.retry.multiplier:2.0}") double multiplier) {
        if (maxAttempts < 1 || initialBackoff.isNegative() || multiplier < 1) {
            throw new IllegalArgumentException("campusdash.retry needs max-attempts >= 1, initial-backoff >= 0 "
                    + "and multiplier >= 1");
        }
        this.maxAttempts = maxAttempts;
        this.initialBackoffMillis = initialBackoff.toMillis();
        this.multiplier = multiplier;
    }

    @Around(value = "@annotation(retry)", argNames = "joinPoint,retry")
    public Object retry(ProceedingJoinPoint joinPoint, Retry retry) throws Throwable {
        String operation = joinPoint.getSignature().toShortString();
        for (int attempt = 1; ; attempt++) {
            try {
                Object result = joinPoint.proceed();
                if (attempt == maxAttempts || !shouldRepeat(retry, result)) {
                    return result;
                }
                log.warn("{} was unsuccessful on attempt {}/{}; retrying in {} ms",
                        operation, attempt, maxAttempts, backoffAfter(attempt));
                if (!pause(backoffAfter(attempt))) {
                    return result;
                }
            } catch (Throwable failure) {
                if (!isTransient(failure)) {
                    throw failure;
                }
                if (attempt == maxAttempts) {
                    log.error("{} failed after {} attempts: {}", operation, attempt, failure.toString());
                    throw giveUp(failure);
                }
                long backoff = backoffAfter(attempt);
                log.warn("{} failed on attempt {}/{} ({}); retrying in {} ms",
                        operation, attempt, maxAttempts, failure, backoff);
                if (!pause(backoff)) {
                    throw giveUp(failure);
                }
            }
        }
    }

    private static boolean shouldRepeat(Retry retry, Object result) {
        if (retry.whenResult().isEmpty()) {
            return false;
        }
        StandardEvaluationContext context = new StandardEvaluationContext();
        context.setVariable("result", result);
        return Boolean.TRUE.equals(PARSER.parseExpression(retry.whenResult()).getValue(context, Boolean.class));
    }

    /** @return false when the thread was interrupted, so the caller stops retrying */
    private static boolean pause(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Wait after the given failed attempt: initial backoff, then multiplied after each further attempt. */
    long backoffAfter(int attempt) {
        return Math.round(initialBackoffMillis * Math.pow(multiplier, attempt - 1));
    }

    static boolean isTransient(Throwable failure) {
        boolean transientFound = false;
        for (Throwable t = failure; t != null; t = t.getCause()) {
            int status = statusOf(t);
            if (status >= 400 && status < 500 && status != 429) {
                return false; // a client error never succeeds by repeating it
            }
            if (t instanceof IOException || t instanceof TimeoutException || t instanceof RetryableException
                    || status == 429 || status == 502 || status == 503 || status == 504) {
                transientFound = true;
            }
        }
        return transientFound;
    }

    private static int statusOf(Throwable t) {
        if (t instanceof ApiException api) {
            return api.getStatus().value();
        }
        if (t instanceof ErrorResponse errorResponse) {
            return errorResponse.getStatusCode().value();
        }
        if (t instanceof FeignException feign) {
            return feign.status();
        }
        return -1;
    }

    private static Throwable giveUp(Throwable failure) {
        if (failure instanceof ApiException || failure instanceof ErrorResponse) {
            return failure;
        }
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "A required service is temporarily unavailable. Please try again shortly.", failure);
    }
}
