package com.r7trztrz.roachopia.desktop.loop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies frame pacing with synthetic pulses and no real-time waits.
 *
 * @author Simon Tian
 */
class FrameClockTest {
    private final FrameClock clock = new FrameClock();

    @Test
    void firstFrameIgnoresTheTimestampOrigin() {
        assertEquals(0.0, clock.tick(50_000_000_000L).orElseThrow());
    }

    @Test
    void skippedPulsesStillContributeToElapsedTime() {
        clock.tick(0);
        assertTrue(clock.tick(8_000_000).isEmpty());
        assertTrue(clock.tick(16_000_000).isEmpty());
        assertEquals(0.017, clock.tick(17_000_000).orElseThrow());
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 90, 120, 144, 240})
    void limitsAverageFrameRateWithoutLosingSimulationTime(int pulseRate) {
        clock.tick(0);
        int frames = 0;
        double total = 0;
        for (int i = 1; i <= pulseRate; i++) {
            var delta = clock.tick(i * 1_000_000_000L / pulseRate);
            if (delta.isPresent()) {
                frames++;
                total += delta.getAsDouble();
            }
        }
        assertEquals(Math.min(60, pulseRate), frames);
        assertEquals(1.0, total, 1e-9);
    }

    @Test
    void longStallIsClampedWithoutCatchUpFrames() {
        clock.tick(0);
        assertEquals(0.1, clock.tick(3_000_000_000L).orElseThrow());
        assertTrue(clock.tick(3_001_000_000L).isEmpty());
        assertEquals(0.017, clock.tick(3_017_000_000L).orElseThrow());
    }

    @Test
    void resetDiscardsPausedTimeAndPartialFrameProgress() {
        clock.tick(0);
        clock.tick(15_000_000);
        clock.reset();
        assertEquals(0.0, clock.tick(600_000_000_000L).orElseThrow());
        assertTrue(clock.tick(600_005_000_000L).isEmpty());
        assertEquals(0.02, clock.tick(600_020_000_000L).orElseThrow());
    }

    @Test
    void duplicateAndOlderPulsesDoNotMoveTheClockBackwards() {
        clock.tick(10_000_000);
        assertTrue(clock.tick(10_000_000).isEmpty());
        assertTrue(clock.tick(1_000_000).isEmpty());
        assertTrue(clock.tick(20_000_000).isEmpty());
        assertEquals(0.02, clock.tick(30_000_000).orElseThrow());
    }
}
