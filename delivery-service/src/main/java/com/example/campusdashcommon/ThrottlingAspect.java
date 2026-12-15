package com.example.campusdashcommon;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.expression.BeanFactoryResolver;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.annotation.Order;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rush-hour ThrottlingAspect (Requirements 5.2, NFR-03): {@code @Around} on the method annotated with
 * {@link Throttled} (place order).
 *
 * <p>During peak hours each restaurant accepts at most {@code max-orders} orders in a sliding {@code window}
 * (default 20 per 10 minutes, 12:00-14:00). Further orders are rejected with {@code 429 ORDER_LIMIT_REACHED}.
 * An order whose method throws (e.g. payment declined) does not count.
 *
 * <p>Thread-safe: each restaurant's counter is updated under its own lock. Limitation: the counters live in the
 * memory of one instance; with several instances of the ordering service each enforces its own limit.
 *
 * <p>Order -200: before RetryAspect (-100) and TransactionAspect (0), so a rejected order costs nothing.
 */
@Aspect
@Component
@Order(-200)
public class ThrottlingAspect {

    private static final Logger log = LoggerFactory.getLogger(ThrottlingAspect.class);

    private final int maxOrders;
    private final Duration window;
    private final LocalTime peakStart;
    private final LocalTime peakEnd;
    private final Clock clock;
    private final BeanFactory beanFactory;

    private final Map<String, Deque<Instant>> ordersByRestaurant = new ConcurrentHashMap<>();
    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer parameterNames = new DefaultParameterNameDiscoverer();

    public ThrottlingAspect(@Value("${campusdash.throttling.max-orders:20}") int maxOrders,
                            @Value("${campusdash.throttling.window:10m}") Duration window,
                            @Value("${campusdash.throttling.peak-start:12:00}") String peakStart,
                            @Value("${campusdash.throttling.peak-end:14:00}") String peakEnd,
                            Optional<Clock> clock, BeanFactory beanFactory) {
        if (maxOrders < 1 || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("campusdash.throttling needs max-orders >= 1 and a positive window");
        }
        this.maxOrders = maxOrders;
        this.window = window;
        this.peakStart = LocalTime.parse(peakStart);
        this.peakEnd = LocalTime.parse(peakEnd);
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
        this.beanFactory = beanFactory;
    }

    @Around("@annotation(throttled)")
    public Object throttle(ProceedingJoinPoint joinPoint, Throttled throttled) throws Throwable {
        Instant now = clock.instant();
        LocalTime time = LocalTime.ofInstant(now, clock.getZone());
        if (time.isBefore(peakStart) || !time.isBefore(peakEnd)) {
            return joinPoint.proceed();
        }
        Object restaurantId = restaurantId(joinPoint, throttled.key());
        if (restaurantId == null) {
            return joinPoint.proceed();
        }

        Deque<Instant> orders = ordersByRestaurant.computeIfAbsent(restaurantId.toString(), id -> new ArrayDeque<>());
        synchronized (orders) {
            while (!orders.isEmpty() && !orders.peekFirst().isAfter(now.minus(window))) {
                orders.pollFirst();
            }
            if (orders.size() >= maxOrders) {
                long secondsLeft = Duration.between(now, orders.peekFirst().plus(window)).toSeconds();
                long minutes = Math.max(1, (secondsLeft + 59) / 60);
                log.warn("Order limit reached for restaurant {} ({} orders per {})", restaurantId, maxOrders, window);
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ORDER_LIMIT_REACHED",
                        "This restaurant is receiving too many orders right now. Please try again in about "
                                + minutes + (minutes == 1 ? " minute." : " minutes."));
            }
            orders.addLast(now);
        }

        try {
            return joinPoint.proceed();
        } catch (Throwable failure) {
            synchronized (orders) {
                orders.removeLastOccurrence(now); // a failed order does not use up the restaurant's capacity
            }
            throw failure;
        }
    }

    private Object restaurantId(ProceedingJoinPoint joinPoint, String keyExpression) {
        MethodBasedEvaluationContext context = new MethodBasedEvaluationContext(null,
                ((MethodSignature) joinPoint.getSignature()).getMethod(), joinPoint.getArgs(), parameterNames);
        context.setBeanResolver(new BeanFactoryResolver(beanFactory));
        return parser.parseExpression(keyExpression).getValue(context);
    }
}
