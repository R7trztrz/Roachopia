package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.SessionValidationResult;

import java.time.Duration;
import java.util.Optional;

/**
 * Fixed production limits. Retry delay is per HTTP attempt, recovery delay is per failed round.
 *
 * @author Simon Tian
 */
public record SessionValidationPolicy(Duration interval) {
    public static final Duration DEFAULT_INTERVAL = Duration.ofMinutes(10);
    public static final Duration BUDGET = Duration.ofSeconds(30);
    public static final Duration REQUEST_LIMIT = Duration.ofSeconds(12);

    public SessionValidationPolicy {
        if (interval.compareTo(Duration.ofSeconds(5)) < 0 || interval.compareTo(Duration.ofDays(1)) > 0) {
            throw new IllegalArgumentException("Unsupported validation interval");
        }
    }

    public static SessionValidationPolicy real(Duration interval) {
        if (interval.compareTo(Duration.ofMinutes(1)) < 0) throw new IllegalArgumentException("Minimum 60 seconds");
        return new SessionValidationPolicy(interval);
    }

    public Optional<Duration> retry(SessionValidationResult failure, int count) {
        if (count < 1 || count > 3 || failure != SessionValidationResult.NETWORK
                && failure != SessionValidationResult.TIMEOUT) return Optional.empty();
        return Optional.of(Duration.ofSeconds(1L << count));
    }

    public Duration recovery(SessionValidationResult failure, long count) {
        if (failure == SessionValidationResult.RATE_LIMITED) return DEFAULT_INTERVAL;
        return Duration.ofMinutes(count == 1 ? 1 : count == 2 ? 2 : count == 3 ? 5 : 10);
    }
}
