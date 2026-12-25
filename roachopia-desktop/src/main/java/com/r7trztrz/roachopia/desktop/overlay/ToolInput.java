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
    private DebugGuides guides;

    void setGuides(DebugGuides guides) {
        this.guides = guides;
    }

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
        if (pointer.zoneAt(point) != PointerZone.PLAYFIELD) {
            return false;
        }
        if (tools.beginCanisterDrag(x, y, CanisterRenderer.HALF_WIDTH, CanisterRenderer.HALF_HEIGHT,
                animations.vacuum().ejectSeconds())) {
            zone = PointerZone.PLAYFIELD;
            visibleTool = null;
            active = false;
            pointer.show(point);
            return true;
        }
        if (tool == null || tools.draggingCanister()) {
            return false;
        }
        if (tool.spec() instanceof ToolSpec.GrabSpec || tool.spec() instanceof ToolSpec.ScoopSpec) {
            if (!tools.press(x, y)) {
                return false;
            }
            pressedAt = now;
            if (guides != null) {
                guides.clearSweep();
            }
            update(point, false);
            return true;
        }
        if (tool.spec() instanceof ToolSpec.VacuumSpec || tool.category() == ToolCategory.CLEANING
                || tool.spec() instanceof ToolSpec.SprayAttackSpec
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
        if (tools.draggingCanister()) {
            update(position, draggingToolbar);
            return;
        }
        var held = tools.activeContinuousTool().orElse(null);
        // Keep timed movement on frame samples, but stop or sell immediately at controls.
        if (tools.selectedTool().filter(tool -> tool.spec() instanceof ToolSpec.VacuumSpec).isPresent()
                && pointer.zoneAt(position) != PointerZone.PLAYFIELD) {
            update(position, draggingToolbar);
            return;
        }
        if (held != null && (held.spec() instanceof ToolSpec.WipeSpec || held.spec() instanceof ToolSpec.GrabSpec
                || held.spec() instanceof ToolSpec.ScoopSpec)) {
            update(position, draggingToolbar);
        }
    }

    void release() {
        if (tools.draggingCanister()) {
            if (zone == PointerZone.PLAYFIELD) {
                tools.dropCanister();
            }
            clear();
        }
        tools.release();
        active = false;
    }

    void update(Point2D position, boolean draggingToolbar) {
        var held = tools.activeContinuousTool().orElse(null);
        if (!draggingToolbar && (tools.draggingCanister()
                || held != null && held.spec() instanceof ToolSpec.ScoopSpec)
                && position != null && pointer.zoneAt(position) != PointerZone.OUTSIDE) {
            // Catch controls crossed entirely between two drag events. Only zone changes
            // split the exact ground sweep, so long unobstructed drags still scan once.
            double x = tools.x();
            double y = tools.y();
            double dx = position.getX() - x;
            double dy = position.getY() - y;
            int steps = (int) Math.ceil(Math.hypot(dx, dy) / 6);
            for (int i = 1; i < steps; i++) {
                var sample = new Point2D(x + dx * i / steps, y + dy * i / steps);
                if (pointer.zoneAt(sample) != zone) {
                    updateSample(sample, false);
                    if (!active && !tools.draggingCanister()) {
                        break;
                    }
                }
            }
        }
        updateSample(position, draggingToolbar);
    }

    private void updateSample(Point2D position, boolean draggingToolbar) {
        var selected = tools.selectedTool();
        var held = tools.activeContinuousTool().orElse(null);
        active = held != null;
        boolean scooping = active && held.spec() instanceof ToolSpec.ScoopSpec;
        var previous = zone;
        zone = pointer.zoneAt(position);
        // A sealed load owns the entire gesture, even when the equipped vacuum is also loaded.
        if (tools.draggingCanister()) {
            if (draggingToolbar || zone == PointerZone.OUTSIDE) {
                tools.release();
                clear();
            } else {
                tools.moveTo(position.getX(), position.getY(), false);
                pointer.show(position);
                if (handoff(previous, false)) {
                    clear();
                }
            }
            return;
        }
        if (scooping && !draggingToolbar && zone != PointerZone.OUTSIDE && previous == PointerZone.PLAYFIELD
                && zone != PointerZone.PLAYFIELD) {
            // Finish the playable portion of a fast drag before settling a shop handoff.
            var edge = pointer.lastPlayable(new Point2D(tools.x(), tools.y()), position);
            sweepTo(edge);
        }
        if (handoff(previous, draggingToolbar)) {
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
        if (scooping && zone == PointerZone.PLAYFIELD && previous == PointerZone.PLAYFIELD) {
            sweepTo(aim);
        } else if (scooping && zone == PointerZone.PLAYFIELD) {
            var edge = pointer.lastPlayable(aim, new Point2D(tools.x(), tools.y()));
            tools.moveTo(edge.getX(), edge.getY(), false);
            sweepTo(aim);
        } else {
            tools.moveTo(aim.getX(), aim.getY(), !scooping);
        }
    }

    /** A drag owns the whole handoff. Hovering can only sell a vacuum on entry. */
    private boolean handoff(PointerZone previous, boolean draggingToolbar) {
        if (draggingToolbar || zone != PointerZone.SHOP) {
            return false;
        }
        if (tools.draggingCanister()) {
            return tools.sellCanister();
        }
        if (previous != PointerZone.SHOP && tools.sellVacuum()) {
            return true;
        }
        return active && tools.selectedTool().orElseThrow().category() == ToolCategory.COLLECTION
                && tools.sellCarried();
    }

    private void sweepTo(Point2D end) {
        if (guides != null) {
            guides.recordSweep(tools.x(), tools.y(), end.getX(), end.getY());
        }
        tools.moveTo(end.getX(), end.getY());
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
        if (guides != null) {
            guides.clearSweep();
        }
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
        var selected = tools.selectedTool().orElse(null);
        int capacity = selected != null
                && selected.spec() instanceof ToolSpec.VacuumSpec spec ? spec.capacity() : 0;
        int load = capacity == 0 ? 0 : tools.vacuumLoad(selected.id()).size();
        return new ToolFrame(followingTool(), position(), active, strikes, pressedAt, tools.carriedCorpses(),
                load, capacity);
    }
}
