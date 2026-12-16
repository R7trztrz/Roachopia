package com.r7trztrz.roachopia.desktop.performance;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks interval and pipeline statistics with a deterministic nanosecond source.
 *
 * @author Simon Tian
 */
class FrameMetricsTest {
    private long now;
    private final FrameMetrics metrics = new FrameMetrics(100, () -> now);

    @Test
    void firstFrameNeedsAnotherStartToEstablishAnInterval() {
        frame(0);
        assertEquals(0, metrics.snapshot().samples());
        frame(20);
        var result = metrics.snapshot();
        assertEquals(1, result.samples());
        assertEquals(50, result.fps());
        assertEquals(20, result.frameMs());
        assertEquals(1, result.logicMs());
        assertEquals(2, result.animationMs());
        assertEquals(3, result.submissionMs());
    }

    @Test
    void usesElapsedTimeInsteadOfAveragingInstantaneousRates() {
        frame(0);
        frame(10);
        frame(40);
        assertEquals(50, metrics.snapshot().fps());
        assertEquals(30, metrics.snapshot().p99Ms());
    }

    @Test
    void keepsUnclampedStallsAndDropsPausedTime() {
        frame(0);
        frame(800);
        assertEquals(800, metrics.snapshot().p99Ms());
        metrics.reset();
        frame(9000);
        assertEquals(0, metrics.snapshot().samples());
        frame(9020);
        assertEquals(20, metrics.snapshot().p99Ms());
    }

    @Test
    void percentileUsesNearestRankWithoutCorruptingEvictionOrder() {
        frame(0);
        frame(500);
        frame(700);
        for (int i = 1; i <= 98; i++) {
            frame(700 + 10 * i);
        }
        assertEquals(200, metrics.snapshot().p99Ms());
        frame(1690);
        assertEquals(100, metrics.snapshot().samples());
        assertEquals(10, metrics.snapshot().p99Ms());
        assertEquals(11.9, metrics.snapshot().frameMs(), 1e-9);
    }

    @Test
    void jvmReadingsRespectUnavailableCounters() {
        var sample = RuntimeMetrics.sample();
        assertTrue(sample.heapBytes() >= 0);
        assertTrue(sample.processCpuPercent() == -1
                || (sample.processCpuPercent() >= 0 && sample.processCpuPercent() <= 100));
        assertTrue(sample.collections() >= -1);
        assertTrue(sample.gcMillis() >= -1);
    }

    private void frame(long startMillis) {
        now = startMillis * 1_000_000;
        metrics.beginFrame();
        now += 1_000_000;
        metrics.logicComplete();
        now += 2_000_000;
        metrics.animationComplete();
        now += 3_000_000;
        metrics.endFrame();
    }
}
