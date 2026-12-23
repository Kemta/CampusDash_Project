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
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Rush-hour ThrottlingAspect (Requirements 5.2, NFR-03): {@code @Around} on the method annotated with
 * {@link Throttled} (place order).
 *
 * <p>During peak hours each restaurant accepts at most {@code max-orders} orders in a sliding {@code window}
 * (default 20 per 10 minutes, 12:00-14:00). Further orders are rejected with {@code 429 ORDER_LIMIT_REACHED}.
 * An order whose method throws (e.g. payment declined) does not count.
 *
 * <p>Thread-safe: each restaurant's counter is updated under its own lock. When the service provides a
 * {@link RecentOrders} bean, accepted orders are counted in its database, so several instances share one limit
 * (orders being placed at the same moment on another instance are not counted yet). Otherwise the counters live in
 * the memory of one instance.
 *
 * <p>A peak that ends before it starts (e.g. 22:00-02:00) goes past midnight.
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
    private final Map<String, AtomicInteger> inProgressByRestaurant = new ConcurrentHashMap<>();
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
        if (!isPeak(time)) {
            return joinPoint.proceed();
        }
        Object restaurantId = restaurantId(joinPoint, throttled.key());
        if (restaurantId == null) {
            return joinPoint.proceed();
        }

        RecentOrders recentOrders = beanFactory.getBeanProvider(RecentOrders.class).getIfAvailable();
        if (recentOrders != null) {
            return throttleShared(joinPoint, restaurantId.toString(), recentOrders, now);
        }
        Deque<Instant> orders = ordersByRestaurant.computeIfAbsent(restaurantId.toString(), id -> new ArrayDeque<>());
        synchronized (orders) {
            while (!orders.isEmpty() && !orders.peekFirst().isAfter(now.minus(window))) {
                orders.pollFirst();
            }
            if (orders.size() >= maxOrders) {
                throw limitReached(restaurantId, Duration.between(now, orders.peekFirst().plus(window)));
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

    /** Accepted orders come from the database; orders still being placed are counted here until they are saved. */
    private Object throttleShared(ProceedingJoinPoint joinPoint, String restaurantId, RecentOrders recentOrders,
                                  Instant now) throws Throwable {
        AtomicInteger inProgress = inProgressByRestaurant.computeIfAbsent(restaurantId, id -> new AtomicInteger());
        synchronized (inProgress) {
            if (recentOrders.countSince(restaurantId, now.minus(window)) + inProgress.get() >= maxOrders) {
                throw limitReached(restaurantId, window);
            }
            inProgress.incrementAndGet();
        }
        try {
            return joinPoint.proceed();
        } finally {
            inProgress.decrementAndGet();
        }
    }

    private boolean isPeak(LocalTime time) {
        boolean started = !time.isBefore(peakStart);
        boolean ended = !time.isBefore(peakEnd);
        return peakEnd.isBefore(peakStart) ? started || !ended : started && !ended;
    }

    private ApiException limitReached(Object restaurantId, Duration retryAfter) {
        long minutes = Math.max(1, (retryAfter.toSeconds() + 59) / 60);
        log.warn("Order limit reached for restaurant {} ({} orders per {})", restaurantId, maxOrders, window);
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ORDER_LIMIT_REACHED",
                "This restaurant is receiving too many orders right now. Please try again in about "
                        + minutes + (minutes == 1 ? " minute." : " minutes."));
    }

    private Object restaurantId(ProceedingJoinPoint joinPoint, String keyExpression) {
        MethodBasedEvaluationContext context = new MethodBasedEvaluationContext(null,
                ((MethodSignature) joinPoint.getSignature()).getMethod(), joinPoint.getArgs(), parameterNames);
        context.setBeanResolver(new BeanFactoryResolver(beanFactory));
        return parser.parseExpression(keyExpression).getValue(context);
    }
}
