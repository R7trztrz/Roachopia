package com.r7trztrz.roachopia.core.tool;

import java.util.ArrayDeque;
import java.util.Optional;

/**
 * Tracks one pointer gesture and preserves wipe segments across frame boundaries.
 * Equipment changes and cargo transfers are coordinated by the controller.
 *
 * @author Simon Tian
 */
final class ToolInputState {
    private final ArrayDeque<ToolController.WipeMotion> motions = new ArrayDeque<>();
    private double x;
    private double y;
    private long gesture;
    private long pressedRevision;
    private boolean pressed;
    private ToolDefinition continuous;

    void moveTo(double x, double y) {
        if (continuous != null && continuous.spec() instanceof ToolSpec.WipeSpec wipe
                && (this.x != x || this.y != y)) {
            motions.add(new ToolController.WipeMotion(gesture, wipe, this.x, this.y, x, y));
        }
        this.x = x;
        this.y = y;
    }

    /** Discrete presses also block repeat events, but have no continuous tool. */
    void press(long revision, ToolDefinition continuous) {
        gesture++;
        pressed = true;
        pressedRevision = revision;
        this.continuous = continuous;
    }

    void release() {
        pressed = false;
        continuous = null;
    }

    void clear() {
        release();
        motions.clear();
    }

    boolean pressed() {
        return pressed;
    }

    boolean replaced(long revision) {
        return pressed && pressedRevision != revision;
    }

    Optional<ToolDefinition> continuousTool() {
        return Optional.ofNullable(continuous);
    }

    Optional<ToolController.WipeMotion> pollWipeMotion() {
        return Optional.ofNullable(motions.poll());
    }

    long gesture() {
        return gesture;
    }

    double x() {
        return x;
    }

    double y() {
        return y;
    }
}
