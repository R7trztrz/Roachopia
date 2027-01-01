package com.r7trztrz.roachopia.bilibili.auth.session;

import org.junit.jupiter.api.Test;
import java.time.Duration;

import static com.r7trztrz.roachopia.core.live.auth.SessionValidationResult.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Bound the real and isolated preview schedules independently.
 *
 * @author Simon Tian
 */
class SessionValidationPolicyTest {
    @Test void recoveryAndRetriesAreDistinct() {
        var policy = SessionValidationPolicy.real(Duration.ofMinutes(10));
        long[] minutes = {1, 2, 5, 10, 10};
        for (int i = 1; i <= 5; i++) assertEquals(minutes[i - 1], policy.recovery(NETWORK, i).toMinutes());
        assertEquals(10, policy.recovery(RATE_LIMITED, 1).toMinutes());
        for (var result : values()) {
            for (int i = 1; i <= 4; i++) {
                var retry = policy.retry(result, i);
                if (i < 4 && (result == NETWORK || result == TIMEOUT)) {
                    assertEquals(1L << i, retry.orElseThrow().toSeconds());
                } else assertTrue(retry.isEmpty());
            }
        }
    }

    @Test void limitsAndTerminalEvidence() {
        assertThrows(IllegalArgumentException.class, () -> SessionValidationPolicy.real(Duration.ofSeconds(59)));
        assertEquals(60, SessionValidationPolicy.real(Duration.ofMinutes(1)).interval().toSeconds());
        assertEquals(5, new SessionValidationPolicy(Duration.ofSeconds(5)).interval().toSeconds());
        assertThrows(IllegalArgumentException.class, () -> new SessionValidationPolicy(Duration.ofSeconds(4)));
        for (var result : values()) {
            assertEquals(result == SIGNED_OUT || result == CREDENTIALS_MISSING || result == IDENTITY_MISMATCH,
                    result.expiresSession());
        }
    }
}
