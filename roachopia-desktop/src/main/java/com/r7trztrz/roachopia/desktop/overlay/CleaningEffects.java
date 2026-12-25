package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.cleaning.CleaningEvent;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import javafx.scene.canvas.GraphicsContext;
import com.r7trztrz.roachopia.desktop.asset.ToolVisuals;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws transient cleaning feedback at the original contact point and poses the held sprite.
 *
 * @author Simon Tian
 */
final class CleaningEffects {
    private static final Color FOAM = Color.web("#d6faffcc");
    private static final Color MINT = Color.web("#4cb7aa");
    private static final Color MIST = Color.web("#a6edffad");
    private final ToolVisuals.Visual bottle;
    private final ToolVisuals.Geometry geometry;
    private final ToolAnimations.Cleaning animation;
    private final List<CleaningEvent> particles = new ArrayList<>();
    private double lastSpray = Double.NEGATIVE_INFINITY;

    CleaningEffects(ToolAnimations.Cleaning animation, ToolVisuals.Visual bottle, ToolVisuals.Geometry geometry) {
        this.geometry = geometry;
        this.bottle = bottle;
        this.animation = animation;
    }

    void add(CleaningEvent event) {
        particles.add(event);
        if (event.kind() == CleaningEvent.Kind.MIST) {
            lastSpray = event.timeSeconds();
        }
    }

    void advance(double now) {
        particles.removeIf(event -> now - event.timeSeconds() >= animation.particleSeconds());
    }

    void clear() {
        particles.clear();
        lastSpray = Double.NEGATIVE_INFINITY;
    }

    void render(GraphicsContext g, double now) {
        if (particles.isEmpty()) {
            return;
        }
        g.save();
        try {
            g.setLineWidth(1.5);
            for (var event : particles) {
                double progress = (now - event.timeSeconds()) / animation.particleSeconds();
                g.setGlobalAlpha(1 - progress);
                if (event.kind() == CleaningEvent.Kind.MIST) {
                    mist(g, event, progress);
                    continue;
                }
                for (int i = 0; i < animation.foamCount(); i++) {
                    double radius = 24 + progress * (30 + i % 4 * 7);
                    double x = event.x() + Math.cos(i * 2.4) * radius;
                    double y = event.y() + Math.sin(i * 2.4) * radius;
                    if (event.kind() == CleaningEvent.Kind.SHINE) {
                        g.setFill(i % 2 == 0 ? Color.WHITE : Color.LEMONCHIFFON);
                        g.beginPath();
                        g.moveTo(x, y - 10);
                        g.quadraticCurveTo(x, y, x + 10, y);
                        g.quadraticCurveTo(x, y, x, y + 10);
                        g.quadraticCurveTo(x, y, x - 10, y);
                        g.quadraticCurveTo(x, y, x, y - 10);
                        g.fill();
                    } else {
                        double size = 5 + i % 4;
                        g.setFill(FOAM);
                        g.fillOval(x - size, y - size, size * 2, size * 2);
                        g.setStroke(Color.WHITE);
                        g.strokeOval(x - size, y - size, size * 2, size * 2);
                    }
                }
            }
        } finally {
            g.restore();
        }
    }

    /** Send droplets through a shallow cone and fade them at the end of their flight. */
    private void mist(GraphicsContext g, CleaningEvent event, double progress) {
        double side = bottle.mirrored(event.x(), event.y(), g.getCanvas().getWidth()) ? -1 : 1;
        // Keep emission aligned with the mirrored bottle landmark.
        double dx = side * (bottle.pointerOffset().x() + (geometry.nozzle().x() - bottle.hotspot().x()) * bottle.width());
        double dy = bottle.pointerOffset().y() + (geometry.nozzle().y() - bottle.hotspot().y()) * bottle.height();
        for (int i = 0; i < animation.mistCount(); i++) {
            double age = progress - i * .18 / animation.mistCount();
            double travel = age / (.35 + (i * 7 % 11) * .009);
            if (travel < 0 || travel >= 1) {
                continue;
            }
            // Fixed endpoints prevent particles from orbiting the target or jittering on repaint.
            double across = ((i * 17 % 37) - 18) * 1.65;
            double along = ((i * 13 % 23) - 11) * 1.3;
            double x = event.x() + dx * (1 - travel) + side * along * travel;
            double y = event.y() + dy * (1 - travel) + across * travel;
            double r = 1.6 + i % 3 + travel;
            g.setGlobalAlpha(Math.min(1, (1 - travel) * 3) * .85);
            g.setFill(i % 3 == 0 ? Color.WHITE : MIST);
            g.fillOval(x - r, y - r, r * 2, r * 2);
        }
    }

    /** The lower half is unobstructed and repeats after half a turn. Draw the grip last. */
    void spinHead(GraphicsContext g, Image image, double width, double now) {
        double angle = now * animation.scrubDegreesPerSecond() % 360;
        g.save();
        try {
            g.setLineCap(StrokeLineCap.ROUND);
            g.setLineWidth(4);
            for (int i = 0; i < animation.arcCount(); i++) {
                double r = width * (i % 2 == 0 ? .39 : .44);
                g.setStroke(i % 2 == 0 ? MINT : Color.WHITE);
                g.strokeArc(-r, -r, 2 * r, 2 * r, -angle + i * 360.0 / animation.arcCount(), animation.arcDegrees(), ArcType.OPEN);
            }
            double unit = image.getWidth();
            double radius = width * geometry.wheelRadius();
            double source = unit * geometry.wheelRadius();
            g.rotate(angle);
            for (int i = 0; i < 2; i++) {
                g.drawImage(image, geometry.wheelCenter().x() * unit - source, geometry.wheelCenter().y() * unit,
                        source * 2, source,
                        -radius, 0, radius * 2, radius);
                g.rotate(180);
            }
        } finally {
            g.restore();
        }
    }

    /** Called inside the renderer's saved, mirrored pointer coordinate system. */
    void pose(GraphicsContext g, ToolId id, boolean active, double now) {
        if (id == ToolId.CLEANING_SPRAY) {
            double kick = animation.recoilAmount() * Math.max(0, 1 - (now - lastSpray) / animation.recoilSeconds());
            g.translate(kick, 0);
            g.rotate(kick);
        } else if (active) {
            var compression = switch (id) {
                case TISSUE -> animation.tissue();
                case SPONGE -> animation.sponge();
                case BRUSH -> {
                    g.translate(Math.sin(now * animation.shakeRate()) * animation.shakeDistance(), 0);
                    yield animation.brush();
                }
                default -> null;
            };
            if (compression != null) {
                g.scale(compression.scaleX(), compression.scaleY());
            }
        }
    }
}
