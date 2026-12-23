package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.combat.CombatEvent;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import javafx.geometry.Point2D;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the moving sight separately from world-space beams fixed at their event times.
 *
 * @author Simon Tian
 */
final class LaserEffects {
    private static final Color GLOW = Color.web("#409de444");
    private static final Color BLUE = Color.web("#1799dd");
    private static final Color SIGHT = Color.web("#14677a");
    private final ToolAssets assets;
    private final ToolAnimations.Laser animation;
    private final List<Segment> segments = new ArrayList<>();
    private double fired = Double.NEGATIVE_INFINITY;

    /**
     * A beam can stop at a grazing contact while the flash belongs at the target center.
     *
     * @author Simon Tian
     */
    private record Segment(CombatEvent.Beam beam, Point2D hit) {}

    LaserEffects(ToolAssets assets, ToolAnimations.Laser animation) {
        this.assets = assets;
        this.animation = animation;
    }

    void add(CombatEvent.Beam beam, List<CombatEvent> events) {
        if (beam.bounce() == 0) {
            fired = beam.timeSeconds();
        }
        Point2D hit = null;
        if (events.size() > 1 && events.get(1) instanceof CombatEvent.Killed killed) {
            var corpse = killed.result().corpse();
            hit = new Point2D(corpse.x(), corpse.y());
        }
        segments.add(new Segment(beam, hit));
    }

    void advance(double now) {
        segments.removeIf(segment -> now >= segment.beam().timeSeconds()
                + Math.max(duration(segment.beam()), animation.flashSeconds()));
    }

    void clear() {
        segments.clear();
        fired = Double.NEGATIVE_INFINITY;
    }

    private double duration(CombatEvent.Beam beam) {
        return beam.bounce() == 0 ? animation.beamSeconds() : animation.arcSeconds();
    }

    void render(GraphicsContext g, double now) {
        if (segments.isEmpty()) {
            return;
        }
        g.save();
        try {
            g.setLineCap(StrokeLineCap.ROUND);
            g.setLineJoin(StrokeLineJoin.ROUND);
            for (var segment : segments) {
                var beam = segment.beam();
                double age = Math.max(0, now - beam.timeSeconds());
                if (age < duration(beam)) {
                    g.setGlobalAlpha(1 - age / duration(beam));
                    drawBeam(g, beam, age);
                }
                if (segment.hit() != null && age < animation.flashSeconds()) {
                    double t = age / animation.flashSeconds();
                    var hit = segment.hit();
                    g.setGlobalAlpha(1 - t);
                    g.setFill(Color.LIGHTCYAN);
                    double r = animation.flashRadius() * (1 - t);
                    g.fillOval(hit.getX() - r, hit.getY() - r, 2 * r, 2 * r);
                    g.setFill(Color.LEMONCHIFFON);
                    for (int i = 0; i < 6; i++) {
                        double angle = i * Math.PI / 3 + t * .4;
                        g.fillOval(hit.getX() + (18 + 22 * t) * Math.cos(angle) - 3,
                                hit.getY() + (18 + 22 * t) * Math.sin(angle) - 3, 6, 6);
                    }
                }
            }
        } finally {
            g.beginPath();
            g.restore();
        }
    }

    private void drawBeam(GraphicsContext g, CombatEvent.Beam beam, double age) {
        g.beginPath();
        g.moveTo(beam.x(), beam.y());
        if (beam.bounce() > 0) {
            double dx = beam.endX() - beam.x();
            double dy = beam.endY() - beam.y();
            double phase = Math.floor(age / animation.flickerSeconds()) * 7 + beam.bounce();
            for (int i = 1; i < 8; i++) {
                double offset = animation.arcJitter() * Math.sin(phase + i * 2.7);
                g.lineTo(beam.x() + dx * i / 8 - dy * offset, beam.y() + dy * i / 8 + dx * offset);
            }
        }
        g.lineTo(beam.endX(), beam.endY());
        stroke(g, GLOW, 14);
        stroke(g, BLUE, 7);
        stroke(g, Color.LIGHTCYAN, 3);
    }

    private static void stroke(GraphicsContext g, Color color, double width) {
        g.setStroke(color);
        g.setLineWidth(width);
        g.stroke();
    }

    /** Recoil moves only the sprite. The shot and crosshair retain the committed coordinates. */
    void drawWeapon(GraphicsContext g, Point2D aim, double now) {
        var canvas = g.getCanvas();
        var muzzle = assets.laserSight().at(aim.getX(), aim.getY(), canvas.getWidth(), canvas.getHeight());
        var visual = assets.visual(ToolId.CHAIN_STUN_GUN);
        double dx = aim.getX() - muzzle.x();
        double dy = aim.getY() - muzzle.y();
        double length = Math.hypot(dx, dy);
        double kick = Math.max(0, 1 - (now - fired) / animation.recoilSeconds());
        double shift = animation.recoilDistance() * kick / length;
        g.save();
        try {
            g.setLineWidth(2);
            g.setStroke(SIGHT);
            g.strokeOval(aim.getX() - 10, aim.getY() - 10, 20, 20);
            g.setFill(Color.WHITE);
            g.fillOval(aim.getX() - 2.8, aim.getY() - 2.8, 5.6, 5.6);
            g.translate(muzzle.x() - dx * shift, muzzle.y() - dy * shift);
            if (muzzle.mirrored()) {
                g.scale(-1, 1);
            }
            double angle = Math.toDegrees(Math.atan2(-dy, Math.abs(dx)));
            g.rotate(angle - animation.barrelDegrees() + animation.recoilDegrees() * kick);
            g.drawImage(assets.image(ToolId.CHAIN_STUN_GUN),
                    -visual.width() * visual.hotspot().x(), -visual.height() * visual.hotspot().y(),
                    visual.width(), visual.height());
        } finally {
            g.restore();
        }
    }
}
