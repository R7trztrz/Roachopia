package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.collection.CollectionTargeting;
import com.r7trztrz.roachopia.core.combat.HitDetection;
import com.r7trztrz.roachopia.core.combat.LaserSight;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.i18n.I18n;
import javafx.geometry.Point2D;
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
        RANGE(I18n.DEVELOPER.text("guide.range")),
        BODY(I18n.DEVELOPER.text("guide.body")),
        STARTLE(I18n.DEVELOPER.text("guide.startle")),
        POINT(I18n.DEVELOPER.text("guide.point")),
        CORPSES(I18n.DEVELOPER.text("guide.corpses")),
        TARGETS(I18n.DEVELOPER.text("guide.targets")),
        SWEEP(I18n.DEVELOPER.text("guide.sweep")),
        CANISTERS(I18n.DEVELOPER.text("guide.canisters"));

        final String label;

        Guide(String label) {
            this.label = label;
        }
    }

    private final EnumSet<Guide> enabled = EnumSet.noneOf(Guide.class);

    // Retain only recent segments, including reversals between two rendered frames.
    private final double[] sweep = new double[4 * 48];
    private int nextSegment;
    private int used;

    void clearSweep() {
        nextSegment = used = 0;
    }

    void recordSweep(double x, double y, double endX, double endY) {
        if (!enabled.contains(Guide.SWEEP) || (x == endX && y == endY)) {
            return;
        }
        sweep[nextSegment] = x;
        sweep[nextSegment + 1] = y;
        sweep[nextSegment + 2] = endX;
        sweep[nextSegment + 3] = endY;
        nextSegment = (nextSegment + 4) % sweep.length;
        used = Math.min(used + 4, sweep.length);
    }

    void set(Guide guide, boolean visible) {
        if (guide == Guide.SWEEP) {
            clearSweep();
        }
        if (visible) {
            enabled.add(guide);
        } else {
            enabled.remove(guide);
        }
    }

    void draw(GraphicsContext graphics, GameWorld world, ToolController tools,
              Point2D playfield, LaserSight sight, double ejectSeconds) {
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
            if (enabled.contains(Guide.CORPSES)) {
                for (var body : world.corpses()) {
                    graphics.setStroke(world.isCollectible(body) ? Color.AQUA : Color.SLATEGRAY);
                    circle(graphics, body.x(), body.y(), CollectionTargeting.PICKUP_RADIUS);
                }
            }
            if (enabled.contains(Guide.CANISTERS)) {
                var drag = tools.canisterDrag().orElse(null);
                graphics.setStroke(Color.AQUA);
                for (var can : world.canisters()) {
                    if (can.ageSeconds(world.gameTimeSeconds()) >= ejectSeconds
                            && (drag == null || !can.id().equals(drag.id()))) {
                        outline(graphics, can.x(), can.y());
                    }
                }
            }
            if (playfield == null || tools.draggingCanister()) {
                return;
            }
            if (enabled.contains(Guide.TARGETS)) {
                var can = tools.previewCanister(playfield.getX(), playfield.getY(),
                        CanisterRenderer.HALF_WIDTH, CanisterRenderer.HALF_HEIGHT, ejectSeconds);
                if (can.isPresent()) {
                    graphics.setStroke(Color.GOLD);
                    outline(graphics, can.get().x(), can.get().y());
                    return;
                }
            }
            var selected = tools.selectedTool().orElse(null);
            if (selected == null) {
                return;
            }
            var spec = selected.spec();
            double x = tools.x();
            double y = tools.y();
            if (enabled.contains(Guide.SWEEP) && spec instanceof ToolSpec.ScoopSpec
                    && tools.activeContinuousTool().isPresent()) {
                graphics.setStroke(Color.DEEPPINK);
                for (int i = 0; i < used; i += 4) {
                    graphics.strokeLine(sweep[i], sweep[i + 1], sweep[i + 2], sweep[i + 3]);
                }
            }
            if (enabled.contains(Guide.TARGETS)) {
                drawTargets(graphics, world, tools, spec, x, y);
            }
            if (enabled.contains(Guide.RANGE)) {
                graphics.setStroke(Color.SPRINGGREEN);
                if (spec instanceof ToolSpec.ChainLightningSpec chain) {
                    var muzzle = sight.at(x, y, world.width(), world.height());
                    var ray = HitDetection.traceRay(world, muzzle.x(), muzzle.y(), x, y);
                    graphics.setLineDashes(6, 5);
                    graphics.strokeLine(muzzle.x(), muzzle.y(), ray.x(), ray.y());
                    graphics.setLineDashes();
                    ray.target().ifPresent(target -> circle(graphics, target.x(), target.y(), chain.chainRadius()));
                } else {
                    circle(graphics, x, y, radius(spec));
                }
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

    /** Preview the current point without consuming cargo or triggering an escape. */
    private static void drawTargets(GraphicsContext g, GameWorld world, ToolController tools,
                                    ToolSpec spec, double x, double y) {
        if (spec instanceof ToolSpec.GrabSpec grab && tools.activeContinuousTool().isEmpty()) {
            var targets = CollectionTargeting.grab(world, grab, x, y);
            targets.bodies().forEach(body -> highlight(g, body));
            targets.startleTarget().ifPresent(roach -> {
                g.setStroke(Color.ORANGE);
                circle(g, roach.x(), roach.y(), HitDetection.bodyRadius(roach) + 4);
            });
        } else if (spec instanceof ToolSpec.ScoopSpec scoop) {
            CollectionTargeting.scoop(world, scoop, tools.carriedCorpses().size(), x, y, x, y)
                    .forEach(body -> highlight(g, body));
        } else if (spec instanceof ToolSpec.VacuumSpec vacuum
                && tools.vacuumLoad(tools.selectedTool().orElseThrow().id()).size() < vacuum.capacity()) {
            CollectionTargeting.vacuum(world, vacuum, x, y).ifPresent(body -> highlight(g, body));
        }
    }

    private static void outline(GraphicsContext g, double x, double y) {
        double w = CanisterRenderer.HALF_WIDTH;
        double h = CanisterRenderer.HALF_HEIGHT;
        g.strokeRect(x - w, y - h, 2 * w, 2 * h);
    }

    private static void highlight(GraphicsContext g, Corpse body) {
        g.setStroke(Color.GOLD);
        circle(g, body.x(), body.y(), CollectionTargeting.PICKUP_RADIUS + 6);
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
        throw new IllegalArgumentException("No circular guide for " + spec);
    }
}
