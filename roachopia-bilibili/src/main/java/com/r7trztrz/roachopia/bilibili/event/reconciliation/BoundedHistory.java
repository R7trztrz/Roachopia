package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Dispatcher-confined FIFO history with a fixed lifetime from first insertion.
 * Neither reads nor duplicate notifications move a key or extend its lifetime.
 *
 * @author Simon Tian
 */
final class BoundedHistory<K> {
    private final LinkedHashMap<K, Long> entries = new LinkedHashMap<>();
    private final int capacity;
    private final long ttl;
    private final LongSupplier clock;
    private long expired;
    private long evicted;

    BoundedHistory(int capacity, Duration lifetime, LongSupplier clock) {
        this.capacity = capacity;
        ttl = lifetime.toNanos();
        this.clock = Objects.requireNonNull(clock);
        if (capacity < 1 || ttl <= 0) throw new IllegalArgumentException("Invalid history bounds");
    }

    boolean remember(K key) {
        Objects.requireNonNull(key);
        long now = clock.getAsLong();
        prune(now);
        if (entries.containsKey(key)) return false;
        if (entries.size() == capacity) {
            entries.remove(entries.keySet().iterator().next());
            evicted++;
        }
        entries.put(key, now);
        return true;
    }

    boolean contains(K key) {
        prune(clock.getAsLong());
        return entries.containsKey(key);
    }

    private void prune(long now) {
        var ages = entries.values().iterator();
        while (ages.hasNext() && now - ages.next() >= ttl) {
            ages.remove();
            expired++;
        }
    }

    long expired() {
        prune(clock.getAsLong());
        return expired;
    }

    long evicted() {
        return evicted;
    }

    void clear() {
        entries.clear();
    }
}
