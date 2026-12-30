package com.r7trztrz.roachopia.core.live;

import java.time.Duration;
import java.util.Objects;

/**
 * One scheduled retry in a logical session. Attempts are one-based and exclude
 * the initial connection. Delay is the original wait, not a running countdown.
 *
 * @author Simon Tian
 */
public record ReconnectInfo(int attempt, int maxAttempts, Duration delay, LiveConnectionException.Reason reason) {
    public ReconnectInfo {
        Objects.requireNonNull(reason, "reason");
        if (attempt < 1 || attempt > maxAttempts || delay.isNegative()) {
            throw new IllegalArgumentException("Invalid retry schedule");
        }
    }
}
