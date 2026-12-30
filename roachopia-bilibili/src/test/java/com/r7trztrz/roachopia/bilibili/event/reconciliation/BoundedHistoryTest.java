package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks insertion order and exact expiry with a controllable clock.
 *
 * @author Simon Tian
 */
class BoundedHistoryTest {
    private final AtomicLong now = new AtomicLong();
    private final BoundedHistory<String, Void> history = new BoundedHistory<>(2, Duration.ofNanos(10), now::get);

    @Test
    void duplicatesNeverRefreshAndExpiredKeysLeaveBeforeEviction() {
        assertTrue(history.remember("a"));
        now.set(9);
        assertFalse(history.remember("a"));
        history.remember("b");
        now.set(10);
        history.remember("c");
        assertFalse(history.contains("a"));
        assertEquals(1, history.expired());
        assertEquals(0, history.evicted());
        assertTrue(history.remember("a"));
    }

    @Test
    void confirmationKeepsOriginalDeadline() {
        var values = new BoundedHistory<String, Long>(2, Duration.ofNanos(10), now::get);
        values.remember("order", 0L);
        now.set(9);
        values.update("order", 100L);
        assertFalse(values.remember("order", 500L));
        assertEquals(100L, values.rememberedValue("order"));
        now.set(10);
        assertTrue(values.remember("order", 500L));
    }

    @Test
    void readsDoNotReorderAndDiagnosticsPruneIdleEntries() {
        history.remember("a");
        history.remember("b");
        assertTrue(history.contains("a"));
        history.remember("c");
        assertFalse(history.contains("a"));
        assertEquals(1, history.evicted());
        now.set(10);
        assertEquals(2, history.expired());
    }

    @Test
    void rejectsInvalidPolicyAndSupportsClockWraparound() {
        var ttl = Duration.ofSeconds(1);
        assertThrows(IllegalArgumentException.class,
                () -> new ReconciliationPolicy(1, ttl, 1, ttl, 0, ttl, 1, ttl));
        assertThrows(IllegalArgumentException.class,
                () -> new ReconciliationPolicy(1, ttl, 1, Duration.ZERO, 1, ttl, 1, ttl));
        now.set(Long.MAX_VALUE - 4);
        history.remember("a");
        now.addAndGet(10);
        assertFalse(history.contains("a"));
    }
}
