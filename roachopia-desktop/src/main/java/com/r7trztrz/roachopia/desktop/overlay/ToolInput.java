package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.overlay.ToolFrame.Strike;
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
    private boolean active;
    private double pressedAt;
    private PointerZone zone = PointerZone.OUTSIDE;

    PointerZone zone() {
        return zone;
    }

    ToolInput(ToolController tools, ToolPointer pointer, ToolAnimations animations) {
        this.tools = tools;
        this.pointer = pointer;
        this.animations = animations;
    }

    boolean press(double x, double y, double now) {
        var tool = tools.selectedTool().orElse(null);
        var point = new Point2D(x, y);
        if (tool == null || pointer.zoneAt(point) != PointerZone.PLAYFIELD) {
            return false;
        }
        if (tool.spec() instanceof ToolSpec.GrabSpec) {
            if (!tools.press(x, y)) {
                return false;
            }
            pressedAt = now;
            update(point, false);
            return true;
        }
        if (tool.category() == ToolCategory.CLEANING || tool.spec() instanceof ToolSpec.SprayAttackSpec
                || tool.spec() instanceof ToolSpec.ChainLightningSpec) {
            return tools.press(x, y);
        }
        if (!(tool.spec() instanceof ToolSpec.StrikeSpec spec) || !tools.press(x, y)) {
            return false;
        }
        strikes.add(new Strike(tool.id(), point, now, spec.impactDelaySeconds(), animations.strikes().get(tool.id())));
        return true;
    }

    /** Keep wipe reversals and final drop coordinates even between simulation frames. */
    void drag(Point2D position, boolean draggingToolbar) {
        var held = tools.activeContinuousTool().orElse(null);
        if (held != null && (held.spec() instanceof ToolSpec.WipeSpec || held.spec() instanceof ToolSpec.GrabSpec)) {
            update(position, draggingToolbar);
        }
    }

    void release() {
        tools.release();
        active = false;
    }

    void update(Point2D position, boolean draggingToolbar) {
        var selected = tools.selectedTool();
        active = tools.activeContinuousTool().isPresent();
        zone = pointer.zoneAt(position);
        // Both drag events and frame samples reach this path. A sale ends the gesture immediately.
        if (zone == PointerZone.SHOP && !draggingToolbar && active
                && selected.orElseThrow().category() == ToolCategory.COLLECTION && tools.sellCarried()) {
            clear();
            return;
        }
        // Cargo can travel across the toolbar to the shop, but cannot start a new pickup there.
        boolean carryingAcrossControls = active && zone != PointerZone.OUTSIDE && zone != PointerZone.PLAYFIELD
                && !tools.carriedCorpses().isEmpty();
        if (selected.isEmpty() || draggingToolbar || (zone != PointerZone.PLAYFIELD && !carryingAcrossControls)) {
            if (active) {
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
        active = false;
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
    ToolFrame frame() {
        return new ToolFrame(followingTool(), position(), active, strikes, pressedAt, tools.carriedCorpses());
    }
}
