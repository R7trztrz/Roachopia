package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies bounded backoff and stability without wall-clock sleeps.
 *
 * @author Simon Tian
 */
class ReconnectPolicyTest {
    private final AtomicLong now = new AtomicLong();
    private final ReconnectPolicy policy = new ReconnectPolicy(now::get);

    @Test
    void permitsFiveDelaysThenReportsExhaustion() {
        int index = 0;
        for (long delay : new long[]{1, 2, 4, 8, 16}) {
            var info = policy.reserve(NETWORK).orElseThrow();
            assertEquals(++index, info.attempt());
            assertEquals(5, info.maxAttempts());
            assertEquals(Duration.ofSeconds(delay), info.delay());
            assertEquals(NETWORK, info.reason());
        }
        assertTrue(policy.reserve(TIMEOUT).isEmpty());
        assertTrue(policy.exhausted(TIMEOUT));
        assertFalse(policy.exhausted(ACCESS_DENIED));
    }

    @Test
    void rejectsAllNonTransientFailures() {
        for (var reason : Reason.values()) {
            assertEquals(reason == NETWORK || reason == TIMEOUT, policy.reserve(reason).isPresent());
        }
    }

    @Test
    void countsFromEachAcknowledgementAndResetsAtSixtySeconds() {
        policy.reserve(TIMEOUT);
        policy.joined();
        now.set(SECONDS.toNanos(59));
        assertEquals(2, policy.reserve(NETWORK).orElseThrow().attempt());
        now.addAndGet(SECONDS.toNanos(100));
        assertEquals(2, policy.consecutiveRetries());
        policy.joined();
        now.addAndGet(SECONDS.toNanos(60));
        assertEquals(0, policy.consecutiveRetries());
        assertEquals(1, policy.reserve(TIMEOUT).orElseThrow().attempt());
    }
}
