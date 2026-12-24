package com.example.order_service.service;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeyedLocksTest {

    private final KeyedLocks locks = new KeyedLocks();

    @Test
    void theSameKeyWaitsAndAnotherKeyDoesNot() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> locks.customer(1L, () -> {
            entered.countDown();
            await(release);
            return "first";
        }));
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<String> same = CompletableFuture.supplyAsync(() -> locks.customer(1L, () -> "same"));

        assertThat(CompletableFuture.supplyAsync(() -> locks.customer(2L, () -> "other"))
                .get(5, TimeUnit.SECONDS)).isEqualTo("other");
        assertThat(CompletableFuture.supplyAsync(() -> locks.order(1L, () -> "order"))
                .get(5, TimeUnit.SECONDS)).isEqualTo("order");
        assertThat(same.isDone()).isFalse();

        release.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo("first");
        assertThat(same.get(5, TimeUnit.SECONDS)).isEqualTo("same");
    }

    @Test
    void aFailureReleasesTheLockAndNothingIsKept() {
        assertThatThrownBy(() -> locks.order(1L, () -> {
            throw new IllegalStateException("failed");
        })).hasMessage("failed");
        assertThat(locks.<String>order(1L, () -> "again")).isEqualTo("again");
        assertThat(locks.size()).isZero();
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
