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
 * Paints a resting roach in the rig's design coordinates. The caller owns
 * placement and canvas clearing. Reuse one renderer for each loaded pack.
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

    /** Draw the whole rim first so adjacent parts do not acquire internal seams. */
    public void render(GraphicsContext graphics) {
        graphics.save();
        try {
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
