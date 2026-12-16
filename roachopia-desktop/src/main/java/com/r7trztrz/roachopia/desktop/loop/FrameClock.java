package com.r7trztrz.roachopia.desktop.loop;

import java.util.OptionalDouble;

/**
 * Converts nanosecond pulse timestamps into variable simulation steps.
 * The clock has no dependency on JavaFX or the system wall clock.
 *
 * @author Simon Tian
 */
final class FrameClock {
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long MAX_DELTA_NANOS = 100_000_000L;

    private int fps = 60;
    private boolean initialized;
    private long lastPulse;
    private long lastFrame;
    private long phase;

    void setFrameRate(int fps) {
        if (fps != 30 && fps != 60) {
            throw new IllegalArgumentException("Expected 30 or 60 FPS");
        }
        this.fps = fps;
    }

    void reset() {
        initialized = false;
    }

    /** An empty result skips the pulse. Zero requests an initial render without advancing time. */
    OptionalDouble tick(long now) {
        if (!initialized) {
            initialized = true;
            lastPulse = lastFrame = now;
            // Accept timestamps rounded down by less than one nanosecond.
            phase = fps - 1;
            return OptionalDouble.of(0);
        }

        long elapsed = now - lastPulse;
        if (elapsed <= 0) {
            return OptionalDouble.empty();
        }
        lastPulse = now;

        // Scale time by FPS to avoid rounding the fractional frame period.
        // Retain fractional progress on fast displays, but discard missed frames.
        phase += Math.min(elapsed, MAX_DELTA_NANOS) * fps;
        if (phase < NANOS_PER_SECOND) {
            return OptionalDouble.empty();
        }
        phase %= NANOS_PER_SECOND;

        // Include skipped pulses in the step, excluding excess time after a stall.
        long delta = Math.min(now - lastFrame, MAX_DELTA_NANOS);
        lastFrame = now;
        return OptionalDouble.of((double) delta / NANOS_PER_SECOND);
    }
}
