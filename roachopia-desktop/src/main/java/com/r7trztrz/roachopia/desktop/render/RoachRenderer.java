package com.r7trztrz.roachopia.desktop.render;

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
 * Paints a resting roach on a shared canvas without clearing other entities.
 * Reuse one renderer for each loaded pack.
 *
 * @author Simon Tian
 */
public final class RoachRenderer {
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
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(headingDegrees)
                || !Double.isFinite(size) || size <= 0) {
            throw new IllegalArgumentException("Expected finite coordinates and heading and a positive finite size");
        }

        graphics.save();
        try {
            // Move the design origin to zero before scaling and rotating the entire pose.
            double scale = size / rig.designSize();
            graphics.translate(x, y);
            graphics.rotate((headingDegrees % 360) - rig.forwardAngle());
            graphics.scale(scale, scale);
            graphics.translate(-rig.origin().x(), -rig.origin().y());

            // Both passes share the same transform, including the procedural strokes.
            graphics.setLineCap(StrokeLineCap.ROUND);
            graphics.setLineJoin(StrokeLineJoin.ROUND);
            drawPass(graphics, true);
            drawPass(graphics, false);
            var face = rig.head().faces().normal();
            drawImage(graphics, face.eyes());
            drawImage(graphics, face.mouth());
        } finally {
            // JavaFX does not include the current path in its saved graphics state.
            graphics.beginPath();
            graphics.restore();
        }
    }

    private void drawPass(GraphicsContext graphics, boolean outline) {
        double extra = outline ? rig.outline().extraStrokeWidth() : 0;
        graphics.setStroke(outline ? rim : legs);
        graphics.setLineWidth(rig.legs().strokeWidth() + extra);
        graphics.beginPath();
        for (var leg : rig.legs().segments()) {
            graphics.moveTo(leg.root().x(), leg.root().y());
            graphics.lineTo(leg.joint().x(), leg.joint().y());
            graphics.lineTo(leg.tip().x(), leg.tip().y());
        }
        graphics.stroke();

        drawLayer(graphics, rig.body(), outline);
        // The membranes stay folded under the covers at rest.
        drawLayer(graphics, rig.wings().coverFar(), outline);
        drawLayer(graphics, rig.wings().coverNear(), outline);

        var head = rig.head();
        graphics.setStroke(outline ? rim : antennae);
        graphics.setLineWidth(head.antennae().strokeWidth() + extra);
        graphics.beginPath();
        for (var curve : head.antennae().curves()) {
            var first = curve.controls().get(0);
            var tip = curve.tip();
            graphics.moveTo(curve.root().x(), curve.root().y());
            if (curve.controls().size() == 1) {
                graphics.quadraticCurveTo(first.x(), first.y(), tip.x(), tip.y());
            } else {
                var second = curve.controls().get(1);
                graphics.bezierCurveTo(first.x(), first.y(), second.x(), second.y(), tip.x(), tip.y());
            }
        }
        graphics.stroke();
        drawImage(graphics, outline ? head.outline() : head.texture());
    }

    private void drawLayer(GraphicsContext graphics, RoachRig.Layer layer, boolean outline) {
        drawImage(graphics, outline ? layer.outline() : layer.texture());
    }

    private void drawImage(GraphicsContext graphics, String path) {
        graphics.drawImage(textures.get(path), 0, 0, rig.designSize(), rig.designSize());
    }
}
