package com.example.campusdashcommon;

import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ThrottlingAspectTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-13T12:30:00Z"));
    private final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();

    @Test
    void acceptsUpToTheLimitThenRejectsWith429() {
        Orders orders = throttled(3);
        for (int i = 0; i < 3; i++) {
            orders.place(7L);
        }

        assertThatThrownBy(() -> orders.place(7L)).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
            assertThat(ex.getCode()).isEqualTo("ORDER_LIMIT_REACHED");
            assertThat(ex.getMessage()).endsWith("Please try again in about 10 minutes.");
        });
        assertThat(orders.placedCount()).isEqualTo(3);
    }

    @Test
    void limitIsPerRestaurant() {
        Orders orders = throttled(1);
        orders.place(7L);

        orders.place(8L);
        assertThatThrownBy(() -> orders.place(7L)).isInstanceOf(ApiException.class);
    }

    @Test
    void windowSlides() {
        Orders orders = throttled(1);
        orders.place(7L);

        clock.advance(Duration.ofMinutes(9));
        assertThatThrownBy(() -> orders.place(7L)).hasMessageEndingWith("about 1 minute.");
        clock.advance(Duration.ofMinutes(1));
        orders.place(7L);
        assertThat(orders.placedCount()).isEqualTo(2);
    }

    @Test
    void outsidePeakHoursThereIsNoLimit() {
        Orders orders = throttled(1);
        clock.set(Instant.parse("2026-12-13T14:00:00Z")); // peak end is exclusive
        orders.place(7L);
        orders.place(7L);
        clock.set(Instant.parse("2026-12-13T11:59:59Z"));
        orders.place(7L);

        assertThat(orders.placedCount()).isEqualTo(3);
    }

    @Test
    void aPeakCanGoPastMidnight() {
        ThrottlingAspect aspect = new ThrottlingAspect(1, Duration.ofMinutes(10), "22:00", "02:00",
                Optional.of(clock), beans);
        AspectJProxyFactory factory = new AspectJProxyFactory(new Orders());
        factory.addAspect(aspect);
        Orders orders = factory.getProxy();
        clock.set(Instant.parse("2026-12-13T21:59:00Z"));
        orders.place(7L);
        orders.place(7L);
        for (String peak : new String[]{"2026-12-13T23:00:00Z", "2026-12-14T01:00:00Z"}) {
            clock.set(Instant.parse(peak));
            orders.place(7L);
            assertThatThrownBy(() -> orders.place(7L)).isInstanceOf(ApiException.class);
        }
    }

    @Test
    void withRecentOrdersTheDatabaseCountIsUsed() {
        AtomicInteger saved = new AtomicInteger(2); // e.g. two orders accepted by another instance
        beans.registerSingleton("recentOrders", (RecentOrders) (restaurant, since) -> {
            assertThat(restaurant).isEqualTo("7");
            assertThat(since).isEqualTo(Instant.parse("2026-12-13T12:20:00Z"));
            return saved.get();
        });
        Orders orders = throttled(3);
        assertThatThrownBy(() -> orders.failingPlace(7L)).hasMessage("payment declined");
        orders.place(7L);
        saved.set(3);
        assertThatThrownBy(() -> orders.place(7L)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getCode()).isEqualTo("ORDER_LIMIT_REACHED"));
    }

    @Test
    void failedOrderDoesNotUseCapacity() {
        Orders orders = throttled(1);
        assertThatThrownBy(() -> orders.failingPlace(7L)).hasMessage("payment declined");

        orders.place(7L);
        assertThat(orders.placedCount()).isEqualTo(1);
    }

    @Test
    void keyCanUseASpringBeanAndANullKeyIsNotThrottled() {
        beans.registerSingleton("carts", new Carts());
        Orders orders = throttled(1);
        orders.placeFromCart(1L); // customer 1's cart is for restaurant 7
        assertThatThrownBy(() -> orders.place(7L)).isInstanceOf(ApiException.class);

        orders.place(null);
        orders.place(null);
    }

    @Test
    void concurrentOrdersNeverExceedTheLimit() throws Exception {
        Orders orders = throttled(20);
        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger rejected = new AtomicInteger();
        List<Future<?>> calls = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            calls.add(pool.submit(() -> {
                start.await();
                try {
                    orders.place(7L);
                } catch (ApiException limitReached) {
                    rejected.incrementAndGet();
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> call : calls) {
            call.get();
        }
        pool.shutdown();

        assertThat(orders.placedCount()).isEqualTo(20);
        assertThat(rejected.get()).isEqualTo(80);
    }

    private Orders throttled(int maxOrders) {
        ThrottlingAspect aspect = new ThrottlingAspect(maxOrders, Duration.ofMinutes(10), "12:00", "14:00",
                Optional.of(clock), beans);
        AspectJProxyFactory factory = new AspectJProxyFactory(new Orders());
        factory.addAspect(aspect);
        return factory.getProxy();
    }

    public static class Orders {

        private final AtomicInteger placed = new AtomicInteger();

        @Throttled(key = "#restaurantId")
        public void place(Long restaurantId) {
            placed.incrementAndGet();
        }

        @Throttled(key = "#restaurantId")
        public void failingPlace(Long restaurantId) {
            throw new IllegalStateException("payment declined");
        }

        @Throttled(key = "@carts.restaurantOf(#p0)")
        public void placeFromCart(Long customerId) {
            placed.incrementAndGet();
        }

        public int placedCount() {
            return placed.get();
        }
    }

    public static class Carts {

        public Long restaurantOf(Long customerId) {
            return 7L;
        }
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void set(Instant instant) {
            now = instant;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }
    }
}
