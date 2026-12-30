package com.r7trztrz.roachopia.core.live;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.NETWORK;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Checks bounds on platform-independent retry notifications.
 *
 * @author Simon Tian
 */
class ReconnectInfoTest {
    @Test
    void rejectsInvalidSchedules() {
        assertThrows(IllegalArgumentException.class, () -> new ReconnectInfo(0, 5, Duration.ZERO, NETWORK));
        assertThrows(IllegalArgumentException.class, () -> new ReconnectInfo(6, 5, Duration.ZERO, NETWORK));
        assertThrows(IllegalArgumentException.class, () -> new ReconnectInfo(1, 5, Duration.ofSeconds(-1), NETWORK));
        assertThrows(NullPointerException.class, () -> new ReconnectInfo(1, 5, Duration.ZERO, null));
    }
}
