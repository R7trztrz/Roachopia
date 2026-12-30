package com.r7trztrz.roachopia.core.live;

import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Traffic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Checks the difference between cumulative traffic and per-message peaks.
 *
 * @author Simon Tian
 */
class LiveDiagnosticsTest {
    @Test
    void aggregatesIndependentAttemptsWithoutChangingEitherSource() {
        var first = new Traffic(3, 400, 300, 900, 7, 5, 1, 0, 1, 1);
        var next = new Traffic(6, 800, 230, 1500, 9, 4, 2, 1, 2, 1);
        var total = new Traffic(9, 1200, 300, 1500, 16, 9, 3, 1, 3, 2);
        assertEquals(total, first.plus(next));
        assertEquals(total, next.plus(first));
        assertEquals(3, first.receivedMessages());
        assertEquals(6, next.receivedMessages());
        assertEquals(first, first.plus(Traffic.EMPTY));
    }
}
