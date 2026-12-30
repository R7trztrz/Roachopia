package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import java.time.Duration;

/**
 * Per-session limits. Deadlines and history ages use monotonic nanoseconds.
 *
 * @author Simon Tian
 */
public record ReconciliationPolicy(int danmakuCapacity, Duration danmakuTtl,
                                   int giftCapacity, Duration giftTtl,
                                   int pendingCapacity, Duration confirmationTimeout,
                                   int completedCapacity, Duration completedTtl) {
    public static final ReconciliationPolicy DEFAULT = new ReconciliationPolicy(
            20_000, Duration.ofMinutes(5), 20_000, Duration.ofMinutes(30),
            2_048, Duration.ofSeconds(3), 4_096, Duration.ofMinutes(30));

    public ReconciliationPolicy {
        check(danmakuCapacity, danmakuTtl);
        check(giftCapacity, giftTtl);
        check(pendingCapacity, confirmationTimeout);
        check(completedCapacity, completedTtl);
    }

    private static void check(int capacity, Duration ttl) {
        if (capacity < 1 || ttl.toNanos() <= 0) throw new IllegalArgumentException("Invalid cache limits");
    }
}
