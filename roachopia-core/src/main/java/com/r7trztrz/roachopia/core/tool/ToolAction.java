package com.r7trztrz.roachopia.core.tool;

import java.util.Objects;

/**
 * An immutable one-shot action retaining its original tool, aim and simulation deadline.
 *
 * @author Simon Tian
 */
public record ToolAction(ToolDefinition tool, double x, double y, double dueSeconds) {
    public ToolAction {
        Objects.requireNonNull(tool, "tool");
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(dueSeconds) || dueSeconds < 0) {
            throw new IllegalArgumentException("Invalid tool action coordinates or deadline");
        }
    }
}
