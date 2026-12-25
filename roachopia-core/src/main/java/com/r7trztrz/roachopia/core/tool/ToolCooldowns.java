package com.r7trztrz.roachopia.core.tool;

import java.util.EnumMap;

/**
 * Keeps an independent deadline per tool using only caller-supplied simulation time.
 * Switching tools or clearing the desktop leaves existing deadlines intact.
 *
 * @author Simon Tian
 */
final class ToolCooldowns {
    private final EnumMap<ToolId, Double> readyAt = new EnumMap<>(ToolId.class);

    void start(ToolId id, double now, double duration) {
        readyAt.put(id, now + duration);
    }

    double remaining(ToolId id, double now) {
        double deadline = readyAt.getOrDefault(id, 0.0);
        // Accumulating frame deltas may leave the clock one representable value short.
        return deadline <= Math.nextUp(now) ? 0 : deadline - now;
    }
}
