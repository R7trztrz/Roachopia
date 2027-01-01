package com.r7trztrz.roachopia.bilibili.auth.qr;

import com.r7trztrz.roachopia.core.live.auth.LoginException;

import java.time.Duration;
import java.util.Optional;

/**
 * Fixed delay after completion and bounded backoff, independent of the challenge lifetime.
 *
 * @author Simon Tian
 */
public record QrPollingPolicy(Duration interval, Duration verificationBudget) {
    public static final QrPollingPolicy DEFAULT = new QrPollingPolicy(Duration.ofSeconds(2), Duration.ofSeconds(30));

    public QrPollingPolicy {
        if (interval.isNegative() || interval.isZero() || verificationBudget.isNegative() || verificationBudget.isZero()) {
            throw new IllegalArgumentException("Expected positive durations");
        }
    }

    public Optional<Duration> retry(LoginException.Reason reason, int failures) {
        if (failures < 1 || failures > 3 || reason != LoginException.Reason.NETWORK
                && reason != LoginException.Reason.TIMEOUT) return Optional.empty();
        return Optional.of(interval.multipliedBy(1L << (failures - 1)));
    }
}
