package com.r7trztrz.roachopia.desktop.performance;

import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * Rolling measurements for one JavaFX game loop. Consecutive frame starts measure
 * pacing independently of the simulation clamp. All calls run on the FX thread.
 *
 * @author Simon Tian
 */
public final class FrameMetrics {
    private final LongSupplier nanoTime;
    private final long[] intervals;
    private final long[] logic;
    private final long[] animation;
    private final long[] submission;
    private int count;
    private int cursor;
    private boolean pending;
    private long start;
    private long updated;
    private long sampled;
    private long submitted;

    public FrameMetrics() {
        this(240, System::nanoTime);
    }

    FrameMetrics(int capacity, LongSupplier nanoTime) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Expected positive capacity");
        }
        this.nanoTime = nanoTime;
        intervals = new long[capacity];
        logic = new long[capacity];
        animation = new long[capacity];
        submission = new long[capacity];
    }

    public void reset() {
        count = cursor = 0;
        pending = false;
    }

    public void beginFrame() {
        long now = nanoTime.getAsLong();
        // Pair each interval with the work done during that interval.
        if (pending && now > start) {
            intervals[cursor] = now - start;
            logic[cursor] = updated - start;
            animation[cursor] = sampled - updated;
            submission[cursor] = submitted - sampled;
            cursor = (cursor + 1) % intervals.length;
            count = Math.min(count + 1, intervals.length);
        }
        pending = false;
        start = now;
    }

    public void logicComplete() {
        updated = nanoTime.getAsLong();
    }

    public void animationComplete() {
        sampled = nanoTime.getAsLong();
    }

    public void endFrame() {
        submitted = nanoTime.getAsLong();
        pending = true;
    }

    /** Compute nearest-rank P99 only on demand, without sorting the ring itself. */
    public Snapshot snapshot() {
        if (count == 0) {
            return new Snapshot(0, 0, 0, 0, 0, 0, 0);
        }
        long[] sorted = Arrays.copyOf(intervals, count);
        Arrays.sort(sorted);
        double p99 = sorted[(int) Math.ceil(count * 0.99) - 1] / 1_000_000.0;
        double mean = meanMillis(intervals);
        return new Snapshot(count, 1000 / mean, mean, p99,
                meanMillis(logic), meanMillis(animation), meanMillis(submission));
    }

    private double meanMillis(long[] samples) {
        double sum = 0;
        for (int i = 0; i < count; i++) {
            sum += samples[i];
        }
        return sum / count / 1_000_000;
    }

    /**
     * CPU-side timings in milliseconds. Submission excludes asynchronous GPU work.
     *
     * @author Simon Tian
     */
    public record Snapshot(int samples, double fps, double frameMs, double p99Ms,
                           double logicMs, double animationMs, double submissionMs) {}
}
