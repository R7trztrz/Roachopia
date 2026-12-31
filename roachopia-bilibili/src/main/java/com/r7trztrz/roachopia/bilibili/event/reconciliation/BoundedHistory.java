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
final class BoundedHistory<K, V> {
    /**
     * First-seen time stays fixed even when a provisional value is resolved.
     *
     * @author Simon Tian
     */
    private record Entry<V>(long firstSeen, V value) {}

    private final LinkedHashMap<K, Entry<V>> entries = new LinkedHashMap<>();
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
        return remember(key, null);
    }

    boolean remember(K key, V value) {
        Objects.requireNonNull(key);
        long now = clock.getAsLong();
        prune(now);
        if (entries.containsKey(key)) return false;
        if (entries.size() == capacity) {
            entries.remove(entries.keySet().iterator().next());
            evicted++;
        }
        entries.put(key, new Entry<>(now, value));
        return true;
    }

    /** Inspect a duplicate immediately after remember, using the same expiry decision. */
    V rememberedValue(K key) {
        var entry = entries.get(key);
        return entry == null ? null : entry.value();
    }

    void update(K key, V value) {
        entries.computeIfPresent(key, (ignored, entry) -> new Entry<>(entry.firstSeen(), value));
    }

    boolean contains(K key) {
        prune(clock.getAsLong());
        return entries.containsKey(key);
    }

    private void prune(long now) {
        var ages = entries.values().iterator();
        while (ages.hasNext() && now - ages.next().firstSeen() >= ttl) {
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
