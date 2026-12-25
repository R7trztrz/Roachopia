package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import javafx.geometry.Point2D;

import java.util.List;

/**
 * Immutable drawing data shared by the interactive overlay and the animation preview.
 * A hidden pointer can still have committed strikes.
 *
 * @author Simon Tian
 */
public record ToolFrame(ToolId followingTool, Point2D position, boolean active, List<Strike> strikes,
                        double pressedAt, List<Corpse> carried, int vacuumLoad, int vacuumCapacity) {
    public ToolFrame(ToolId followingTool, Point2D position, boolean active, List<Strike> strikes) {
        this(followingTool, position, active, strikes, 0, List.of(), 0, 0);
    }

    public ToolFrame {
        strikes = List.copyOf(strikes);
        carried = List.copyOf(carried);
    }

    /**
     * A committed press holds the aim point through impact and recovery.
     *
     * @author Simon Tian
     */
    public record Strike(ToolId id, Point2D target, double start, double delay, ToolAnimations.Strike animation) {
        public boolean finished(double now) {
            return Math.nextUp(now) >= start + delay + animation.recoverySeconds();
        }
    }
}
