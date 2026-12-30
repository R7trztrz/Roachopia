package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.live.LiveConnectionException;

import java.time.Duration;
import java.util.function.LongSupplier;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.TIMEOUT;

/**
 * Monotonic budget shared by every stage of one initialization attempt.
 *
 * @author Simon Tian
 */
final class Deadline {
    static final Duration DEFAULT = Duration.ofSeconds(30);
    private final LongSupplier clock;
    private final long start;
    private final long budget;

    Deadline(Duration duration, LongSupplier clock) {
        this.clock = clock;
        budget = duration.toNanos();
        if (budget <= 0) {
            throw new IllegalArgumentException("Expected a positive initialization timeout");
        }
        start = clock.getAsLong();
    }

    Duration remaining() {
        long left = budget - (clock.getAsLong() - start);
        if (left <= 0) {
            throw new LiveConnectionException(TIMEOUT);
        }
        return Duration.ofNanos(left);
    }
}
