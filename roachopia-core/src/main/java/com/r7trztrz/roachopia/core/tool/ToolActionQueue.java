package com.r7trztrz.roachopia.core.tool;

import java.util.Comparator;
import java.util.Optional;
import java.util.PriorityQueue;

/**
 * Orders committed actions by simulation deadline, preserving submission order for ties.
 * The timeline retains responsibility for ordering actions relative to continuous effects.
 *
 * @author Simon Tian
 */
final class ToolActionQueue {
    /**
     * Sequence numbers are local to the queue and do not affect action equality.
     *
     * @author Simon Tian
     */
    private record Entry(ToolAction action, long sequence) {
    }

    private final PriorityQueue<Entry> entries = new PriorityQueue<>(
            Comparator.comparingDouble((Entry entry) -> entry.action().dueSeconds())
                    .thenComparingLong(Entry::sequence));
    private long nextSequence;

    void add(ToolAction action) {
        entries.add(new Entry(action, nextSequence++));
    }

    double secondsUntilNext(double now) {
        var next = entries.peek();
        if (next == null) {
            return Double.POSITIVE_INFINITY;
        }
        double deadline = next.action().dueSeconds();
        // Apply rounding tolerance only to readiness, keeping the comparator transitive.
        return deadline <= Math.nextUp(now) ? 0 : deadline - now;
    }

    Optional<ToolAction> pollReady(double now) {
        return secondsUntilNext(now) == 0 ? Optional.of(entries.remove().action()) : Optional.empty();
    }

    void clear() {
        entries.clear();
        nextSequence = 0;
    }
}
