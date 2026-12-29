package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.TIMEOUT;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the attempt clock without sleeping or using wall time.
 *
 * @author Simon Tian
 */
class DeadlineTest {
    @Test
    void eachAttemptGetsItsOwnBudgetEvenAcrossNanoTimeWraparound() {
        var clock = new AtomicLong(Long.MAX_VALUE - 1);
        var first = new Deadline(Deadline.DEFAULT, clock::get);
        assertEquals(Duration.ofSeconds(30), first.remaining());
        clock.addAndGet(Duration.ofSeconds(27).toNanos());
        assertEquals(Duration.ofSeconds(3), first.remaining());
        var second = new Deadline(Deadline.DEFAULT, clock::get);
        clock.addAndGet(Duration.ofSeconds(3).toNanos());
        assertEquals(TIMEOUT, assertThrows(LiveConnectionException.class, first::remaining).reason());
        assertEquals(Duration.ofSeconds(27), second.remaining());
    }

    @Test
    void rejectsNonPositiveBudgets() {
        assertThrows(IllegalArgumentException.class, () -> new Deadline(Duration.ZERO, System::nanoTime));
    }
}
