package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import javafx.geometry.Point2D;

import java.util.ArrayList;
import java.util.List;

/**
 * Routes pointer samples and button presses to the equipped tool. Committed strikes
 * keep their original targets independently of the current selection.
 *
 * @author Simon Tian
 */
final class ToolInput {
    private final ToolController tools;
    private final ToolPointer pointer;
    private final ToolAnimations animations;
    private final List<Strike> strikes = new ArrayList<>();
    private ToolId visibleTool;
    private boolean spraying;

    /**
     * A committed press holds the aim point through impact and recovery.
     *
     * @author Simon Tian
     */
    record Strike(ToolId id, Point2D target, double start, double delay, ToolAnimations.Strike animation) {
        boolean finished(double now) {
            return Math.nextUp(now) >= start + delay + animation.recoverySeconds();
        }
    }

    ToolInput(ToolController tools, ToolPointer pointer, ToolAnimations animations) {
        this.tools = tools;
        this.pointer = pointer;
        this.animations = animations;
    }

    boolean press(double x, double y, double now) {
        var tool = tools.selectedTool().orElse(null);
        var point = new Point2D(x, y);
        if (tool == null || !pointer.accepts(point)) {
            return false;
        }
        if (tool.spec() instanceof ToolSpec.SprayAttackSpec) {
            return tools.press(x, y);
        }
        if (!(tool.spec() instanceof ToolSpec.StrikeSpec spec) || !tools.press(x, y)) {
            return false;
        }
        strikes.add(new Strike(tool.id(), point, now, spec.impactDelaySeconds(), animations.strikes().get(tool.id())));
        return true;
    }

    void release() {
        tools.release();
        spraying = false;
    }

    void update(Point2D position, boolean draggingToolbar) {
        var selected = tools.selectedTool();
        spraying = tools.activeContinuousTool().filter(tool -> tool.id() == ToolId.INSECTICIDE).isPresent();
        if (selected.isEmpty() || draggingToolbar || !pointer.accepts(position)) {
            // Require a fresh press after crossing a control or leaving the playfield.
            if (spraying) {
                release();
            }
            clear();
            return;
        }
        visibleTool = selected.get().id();
        pointer.show(position);
        var locked = lockedTarget();
        var aim = locked == null ? position : locked;
        tools.moveTo(aim.getX(), aim.getY());
    }

    /** Release the diagnostic aim on the same frame as the recovered tool. */
    void advance(double now) {
        if (!strikes.isEmpty() && strikes.removeIf(strike -> strike.finished(now))
                && isVisible() && lockedTarget() == null) {
            tools.moveTo(position().getX(), position().getY());
        }
    }

    private Point2D lockedTarget() {
        for (var strike : strikes) {
            if (strike.id() == visibleTool) {
                return strike.target();
            }
        }
        return null;
    }

    boolean clear() {
        visibleTool = null;
        spraying = false;
        return pointer.clear();
    }

    void clearDesktop() {
        strikes.clear();
        clear();
    }

    boolean isVisible() {
        return visibleTool != null;
    }

    private ToolId followingTool() {
        return lockedTarget() == null ? visibleTool : null;
    }

    private Point2D position() {
        return pointer.position();
    }

    /** Freeze the requested drawing state so a repaint cannot change or resample input. */
    Frame frame() {
        return new Frame(followingTool(), position(), spraying, strikes);
    }

    /**
     * One read-only drawing sample. A hidden pointer can still have committed strikes.
     *
     * @author Simon Tian
     */
    record Frame(ToolId followingTool, Point2D position, boolean spraying, List<Strike> strikes) {
        Frame {
            strikes = List.copyOf(strikes);
        }
    }
}
