package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import com.r7trztrz.roachopia.core.live.ReconnectInfo;

import java.time.Duration;
import java.util.Optional;
import java.util.function.LongSupplier;

import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * Retry budget for one session. Reserving a slot spends it, so skipping the
 * delay never replenishes the budget. Only an acknowledged join starts stability.
 *
 * @author Simon Tian
 */
final class ReconnectPolicy {
    private static final int LIMIT = 5;
    private static final long STABLE_NANOS = SECONDS.toNanos(60);
    private final LongSupplier clock;
    private int used;
    private boolean connected;
    private long joinedAt;

    ReconnectPolicy(LongSupplier clock) {
        this.clock = clock;
    }

    void joined() {
        connected = true;
        joinedAt = clock.getAsLong();
    }

    int consecutiveRetries() {
        return connected && clock.getAsLong() - joinedAt >= STABLE_NANOS ? 0 : used;
    }

    private static boolean retryable(Reason reason) {
        return reason == Reason.NETWORK || reason == Reason.TIMEOUT;
    }

    boolean exhausted(Reason reason) {
        return retryable(reason) && consecutiveRetries() == LIMIT;
    }

    Optional<ReconnectInfo> reserve(Reason reason) {
        used = consecutiveRetries();
        connected = false;
        if (!retryable(reason) || used == LIMIT) return Optional.empty();
        var delay = Duration.ofSeconds(1L << used);
        return Optional.of(new ReconnectInfo(++used, LIMIT, delay, reason));
    }
}
