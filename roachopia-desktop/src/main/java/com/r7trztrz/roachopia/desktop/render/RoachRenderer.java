package com.r7trztrz.roachopia.desktop.render;

import com.r7trztrz.roachopia.desktop.animation.FlightPose;
import com.r7trztrz.roachopia.desktop.animation.RoachPose;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.RoachRig;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

import java.io.IOException;
import java.util.Map;

/**
 * Paints a posed roach on a shared canvas without clearing other entities.
 * Reuse one renderer for each loaded pack.
 *
 * @author Simon Tian
 */
public final class RoachRenderer {
    private static final Color SHADOW = Color.rgb(50, 33, 22, 0.23);
    private final RoachRig rig;
    private final Map<String, Image> textures;
    private final Color rim;
    private final Color legs;
    private final Color antennae;

    public RoachRenderer(RoachAssets assets, String packId) throws IOException {
        rig = assets.rig();
        textures = assets.textures(packId);
        rim = Color.web(rig.outline().color());
        legs = Color.web(rig.legs().color());
        antennae = Color.web(rig.head().antennae().color());
    }

    /** Draw the untransformed artwork in its original design coordinates. */
    public void render(GraphicsContext graphics) {
        renderAt(graphics, rig.origin().x(), rig.origin().y(), rig.designSize(), rig.forwardAngle());
    }

    /**
     * Place the rig origin at (x, y) in the caller's coordinate system.
     * Size is the unrotated design square's side in logical pixels.
     * Headings are clockwise degrees from the right, with positive Y down.
     */
    public void renderAt(GraphicsContext graphics, double x, double y, double size, double headingDegrees) {
        renderAt(graphics, x, y, size, headingDegrees, RoachPose.REST);
    }

    /** Apply one sampled pose to both the outline and the artwork. */
    public void renderAt(GraphicsContext graphics, double x, double y, double size,
                         double headingDegrees, RoachPose pose) {
        paint(graphics, x, y, size, headingDegrees, pose, false);
    }

    /** Bake the folded, limp pose once, in the same coordinates as the living rig. */
    void paintDead(GraphicsContext graphics, double size) {
        var limp = new RoachPose(1, 0, 0, -7, 0, 0, 0, 0, 0, 1, 36, 0, FlightPose.FOLDED);
        paint(graphics, size / 2, size / 2, size, rig.forwardAngle(), limp, true);
    }

    private void paint(GraphicsContext graphics, double x, double y, double size,
                       double headingDegrees, RoachPose pose, boolean dead) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(headingDegrees)
                || !Double.isFinite(size) || size <= 0) {
            throw new IllegalArgumentException("Expected finite coordinates and heading and a positive finite size");
        }

        graphics.save();
        try {
            // Move the design origin to zero before scaling and rotating the entire pose.
            double scale = size / rig.designSize();
            graphics.translate(x, y);
            // Height and the ground shadow stay vertical in screen space.
            var flight = pose.flight();
            if (flight.lift() > 0) {
                double width = size * (0.65 - 0.17 * flight.lift());
                double alpha = graphics.getGlobalAlpha();
                graphics.setGlobalAlpha(alpha * flight.lift());
                graphics.setFill(SHADOW);
                graphics.fillOval(-width / 2, size * 0.08, width, size * 0.22);
                graphics.setGlobalAlpha(alpha);
                graphics.translate(0, -size * 0.13 * flight.altitude());
            }
            double rotation = (headingDegrees % 360) - rig.forwardAngle();
            graphics.rotate(rotation);
            if (pose.startle() > 0.1) {
                drawAlert(graphics, size, pose.startle(), rotation);
            }
            graphics.scale(scale, scale);
            graphics.translate(0, pose.bodyOffsetY());
            graphics.rotate(pose.bodyRotation());
            graphics.scale(pose.bodyScale(), pose.bodyScaleY());
            graphics.translate(-rig.origin().x(), -rig.origin().y());

            // Both passes share the same transform, including the procedural strokes.
            graphics.setLineCap(StrokeLineCap.ROUND);
            graphics.setLineJoin(StrokeLineJoin.ROUND);
            drawPass(graphics, true, pose, dead);
            drawPass(graphics, false, pose, dead);
        } finally {
            // JavaFX does not include the current path in its saved graphics state.
            graphics.beginPath();
            graphics.restore();
        }
    }

    /** Keep the punctuation upright even when the roach faces down. */
    private void drawAlert(GraphicsContext graphics, double size, double intensity, double rotation) {
        graphics.save();
        try {
            graphics.translate(-0.53 * size, -0.23 * size);
            graphics.rotate(-rotation);
            double scale = size / rig.designSize() * (0.7 + 0.3 * intensity);
            graphics.scale(scale, scale);
            graphics.rotate(-12);
            graphics.setLineCap(StrokeLineCap.ROUND);
            graphics.setStroke(rim);
            graphics.setLineWidth(39);
            graphics.strokeLine(0, -47, 0, 6);
            graphics.setFill(rim);
            graphics.fillOval(-20, 28, 40, 40);
            graphics.setStroke(legs);
            graphics.setLineWidth(23);
            graphics.strokeLine(0, -47, 0, 6);
            graphics.setFill(legs);
            graphics.fillOval(-12, 36, 24, 24);
        } finally {
            graphics.restore();
        }
    }

    private void drawPass(GraphicsContext graphics, boolean outline, RoachPose pose, boolean dead) {
        double extra = outline ? rig.outline().extraStrokeWidth() : 0;
        graphics.setStroke(outline ? rim : legs);
        graphics.setLineWidth(rig.legs().strokeWidth() + extra);
        graphics.beginPath();
        for (var leg : rig.legs().segments()) {
            // Project the alternating tripod gait onto the diagonal axes of the rig.
            double side = leg.root().y() < rig.origin().y() ? -1 : 1;
            double reach = pose.legReach(leg.phaseGroup());
            double lift = side * pose.legLift(leg.phaseGroup());
            double dx = reach * 0.90 - lift * 0.44;
            double dy = -reach * 0.44 - lift * 0.90 - pose.bodyOffsetY();
            double tuck = pose.flight().lift() * side * 27;
            if (tuck != 0) {
                graphics.save();
                graphics.translate(leg.root().x(), leg.root().y());
                graphics.rotate(tuck);
                graphics.translate(-leg.root().x(), -leg.root().y());
            }
            graphics.moveTo(leg.root().x(), leg.root().y());
            graphics.lineTo(leg.joint().x() + dx * 0.52 + lift * 0.24,
                    leg.joint().y() + dy * 0.48 + lift * 0.48);
            graphics.lineTo(leg.tip().x() + dx, leg.tip().y() + dy);
            if (tuck != 0) {
                graphics.restore();
            }
        }
        graphics.stroke();

        drawLayer(graphics, rig.body(), outline);
        drawWings(graphics, outline, pose.flight());

        graphics.save();
        try {
            var pivot = rig.head().pivot();
            graphics.translate(pivot.x(), pivot.y());
            graphics.rotate(pose.headRotation());
            graphics.translate(-pivot.x(), -pivot.y());
            drawHead(graphics, outline, pose, extra, dead);
        } finally {
            graphics.restore();
        }
    }

    private void drawWings(GraphicsContext graphics, boolean outline, FlightPose flight) {
        var wings = rig.wings();
        if (flight.coverAngle() == 0 && flight.spread() == 0) {
            drawLayer(graphics, wings.coverFar(), outline);
            drawLayer(graphics, wings.coverNear(), outline);
            return;
        }
        if (flight.spread() > 0) {
            double angle = 89 + flight.beat() * 17;
            double width = flight.spread() * (0.87 + 0.13 * flight.beat());
            drawWing(graphics, wings.membraneFar(), outline, -angle - 26, width, flight.spread());
            drawWing(graphics, wings.membraneNear(), outline, angle - 26, width, flight.spread());
        }
        drawWing(graphics, wings.coverFar(), outline, -flight.coverAngle(), 1, 1);
        drawWing(graphics, wings.coverNear(), outline, flight.coverAngle(), 1, 1);
    }

    private void drawWing(GraphicsContext graphics, RoachRig.Layer layer, boolean outline,
                          double angle, double scaleX, double scaleY) {
        var pivot = rig.wings().pivot();
        graphics.save();
        try {
            graphics.translate(pivot.x(), pivot.y());
            graphics.rotate(angle);
            graphics.scale(scaleX, scaleY);
            graphics.translate(-pivot.x(), -pivot.y());
            drawLayer(graphics, layer, outline);
        } finally {
            graphics.restore();
        }
    }

    private void drawHead(GraphicsContext graphics, boolean outline, RoachPose pose, double extra, boolean dead) {
        var head = rig.head();
        double u = pose.antennaU();
        double v = pose.antennaV();
        double sweep = pose.antennaSweep();
        double drop = pose.antennaDrop();
        graphics.setStroke(outline ? rim : antennae);
        graphics.setLineWidth(head.antennae().strokeWidth() + extra);
        graphics.beginPath();
        for (var curve : head.antennae().curves()) {
            var first = curve.controls().get(0);
            var tip = curve.tip();
            graphics.moveTo(curve.root().x(), curve.root().y());
            if (curve.controls().size() == 1) {
                graphics.quadraticCurveTo(first.x() + v, first.y() + drop,
                        tip.x() + 2 * v + sweep, tip.y() + u - sweep * 0.5 + drop);
            } else {
                var second = curve.controls().get(1);
                graphics.bezierCurveTo(first.x(), first.y(), second.x() + sweep, second.y() + u + drop,
                        tip.x() + u + sweep, tip.y() + 2 * u - sweep + drop);
            }
        }
        graphics.stroke();
        drawImage(graphics, outline ? head.outline() : head.texture());
        if (!outline) {
            var faces = head.faces();
            var face = dead ? faces.dead() : (pose.startle() > 0.25 ? faces.scared() : faces.normal());
            if (pose.startle() > 0) {
                var pivot = head.eyesPivot();
                graphics.save();
                graphics.translate(0, pivot.y());
                graphics.scale(1, 1 + 0.8 * pose.startle());
                graphics.translate(0, -pivot.y());
                drawImage(graphics, face.eyes());
                graphics.restore();
            } else {
                drawImage(graphics, face.eyes());
            }
            drawImage(graphics, face.mouth());
        }
    }

    private void drawLayer(GraphicsContext graphics, RoachRig.Layer layer, boolean outline) {
        drawImage(graphics, outline ? layer.outline() : layer.texture());
    }

    private void drawImage(GraphicsContext graphics, String path) {
        graphics.drawImage(textures.get(path), 0, 0, rig.designSize(), rig.designSize());
    }
}
