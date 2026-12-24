package com.example.order_service.service;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * One lock per customer or order, so slow calls for one customer do not make the others wait. It covers this
 * instance; between instances the version columns of Cart and Order stop conflicting changes.
 */
@Component
public class KeyedLocks {

    private static final class Entry {
        private final ReentrantLock lock = new ReentrantLock();
        private int users;
    }

    private final ConcurrentHashMap<String, Entry> entries =
            new ConcurrentHashMap<>();

    public <T> T customer(Long customerId, Supplier<T> action) {
        return withLock("customer-" + customerId, action);
    }

    public <T> T order(Long orderId, Supplier<T> action) {
        return withLock("order-" + orderId, action);
    }

    private <T> T withLock(String key, Supplier<T> action) {

        Entry entry = entries.compute(key, (unused, existing) -> {
            Entry current = existing == null ? new Entry() : existing;
            current.users++;
            return current;
        });

        entry.lock.lock();

        try {
            return action.get();
        } finally {
            entry.lock.unlock();
            entries.computeIfPresent(key, (unused, current) ->
                    --current.users == 0 ? null : current);
        }
    }

    int size() {
        return entries.size();
    }
}
