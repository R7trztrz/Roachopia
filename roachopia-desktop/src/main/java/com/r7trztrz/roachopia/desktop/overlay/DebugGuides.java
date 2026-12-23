package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.combat.HitDetection;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

import java.util.EnumSet;

/**
 * Developer-only geometry drawn in world coordinates without additional input nodes.
 *
 * @author Simon Tian
 */
final class DebugGuides {
    /**
     * Independently enabled visual diagnostics.
     *
     * @author Simon Tian
     */
    enum Guide {
        RANGE("工具作用范围"), BODY("蟑螂碰撞圆"), STARTLE("拍击惊吓范围"), POINT("鼠标作用点");

        final String label;

        Guide(String label) {
            this.label = label;
        }
    }

    private final EnumSet<Guide> enabled = EnumSet.noneOf(Guide.class);

    void set(Guide guide, boolean visible) {
        if (visible) {
            enabled.add(guide);
        } else {
            enabled.remove(guide);
        }
    }

    void draw(GraphicsContext graphics, GameWorld world, ToolController tools, boolean pointerVisible) {
        if (enabled.isEmpty()) {
            return;
        }
        graphics.save();
        try {
            graphics.setLineWidth(2);
            if (enabled.contains(Guide.BODY)) {
                graphics.setStroke(Color.DEEPSKYBLUE);
                for (var roach : world.roaches()) {
                    circle(graphics, roach.x(), roach.y(), HitDetection.bodyRadius(roach));
                }
            }
            if (!pointerVisible) {
                return;
            }
            var spec = tools.selectedTool().orElseThrow().spec();
            double x = tools.x();
            double y = tools.y();
            if (enabled.contains(Guide.RANGE)) {
                graphics.setStroke(Color.SPRINGGREEN);
                circle(graphics, x, y, radius(spec));
            }
            if (enabled.contains(Guide.STARTLE) && spec instanceof ToolSpec.StrikeSpec strike) {
                graphics.setStroke(Color.ORANGE);
                graphics.setLineDashes(6, 4);
                circle(graphics, x, y, strike.startleRadius());
            }
            if (enabled.contains(Guide.POINT)) {
                graphics.setFill(Color.WHITE);
                graphics.fillOval(x - 5, y - 5, 10, 10);
                graphics.setFill(Color.CRIMSON);
                graphics.fillOval(x - 3, y - 3, 6, 6);
            }
        } finally {
            graphics.restore();
        }
    }

    private static void circle(GraphicsContext graphics, double x, double y, double radius) {
        graphics.strokeOval(x - radius, y - radius, radius * 2, radius * 2);
    }

    private static double radius(ToolSpec spec) {
        if (spec instanceof ToolSpec.StrikeSpec strike) return strike.radius();
        if (spec instanceof ToolSpec.SprayAttackSpec spray) return spray.radius();
        if (spec instanceof ToolSpec.WipeSpec wipe) return wipe.radius();
        if (spec instanceof ToolSpec.SprayCleanSpec clean) return clean.radius();
        if (spec instanceof ToolSpec.ScrubSpec scrub) return scrub.radius();
        if (spec instanceof ToolSpec.GrabSpec grab) return grab.radius();
        if (spec instanceof ToolSpec.ScoopSpec scoop) return scoop.radius();
        if (spec instanceof ToolSpec.VacuumSpec vacuum) return vacuum.radius();
        // Preview the bounce search disk assuming a first hit at the aim point.
        return ((ToolSpec.ChainLightningSpec) spec).chainRadius();
    }
}
