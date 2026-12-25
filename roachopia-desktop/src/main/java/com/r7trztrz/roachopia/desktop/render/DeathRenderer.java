package com.r7trztrz.roachopia.desktop.render;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.entity.CorpseAppearance;
import com.r7trztrz.roachopia.core.entity.Stain;
import com.r7trztrz.roachopia.core.world.GameWorld;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.effect.ColorAdjust;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;

import java.util.EnumMap;

/**
 * Draws persistent floor layers. Shared sprites keep the cache independent of kill count.
 *
 * @author Simon Tian
 */
final class DeathRenderer {
    private final EnumMap<Stain.Shape, Image> slime = new EnumMap<>(Stain.Shape.class);
    private final Image dead;
    private final Image charred;
    private final double forwardAngle;

    DeathRenderer(RoachRenderer common, double forwardAngle) {
        this.forwardAngle = forwardAngle;
        var parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        var sprite = new Canvas(256, 256);
        common.paintDead(sprite.getGraphicsContext2D(), sprite.getWidth());
        dead = sprite.snapshot(parameters, null);
        sprite.setEffect(new ColorAdjust(0, -0.86, -0.46, 0.18));
        charred = sprite.snapshot(parameters, null);
        for (var shape : Stain.Shape.values()) {
            slime.put(shape, splatter(shape).snapshot(parameters, null));
        }
    }

    void render(GraphicsContext graphics, GameWorld world) {
        double now = world.gameTimeSeconds();
        for (var stain : world.stains()) {
            drawStain(graphics, stain, now);
        }
        for (var corpse : world.corpses()) {
            drawCorpse(graphics, corpse, now, world.config().baseSize());
        }
    }

    void drawStain(GraphicsContext g, Stain stain, double now) {
        double t = progress(now, stain.createdAtSeconds());
        // Expand quickly under the slipper, overshoot, then settle at the cleaning footprint.
        double size = stain.size() * (1 - 0.75 * Math.pow(1 - t, 5) + 0.12 * Math.sin(Math.PI * t));
        g.save();
        g.translate(stain.x(), stain.y());
        g.rotate(stain.rotation());
        g.setGlobalAlpha(g.getGlobalAlpha() * stain.opacity());
        g.drawImage(slime.get(stain.shape()), -size / 2, -size / 2, size, size);
        g.restore();
    }

    Image texture(Corpse corpse) {
        return corpse.corpseAppearance() == CorpseAppearance.CHARRED ? charred : dead;
    }

    double rotation(Corpse corpse) {
        return corpse.heading() - forwardAngle;
    }

    private void drawCorpse(GraphicsContext g, Corpse corpse, double now, double size) {
        double t = progress(now, corpse.deathTimeSeconds());
        g.save();
        g.translate(corpse.x(), corpse.y());
        drawPose(g, corpse, size, Math.sin(Math.PI * t) * (1 - t), t);
        g.restore();
    }

    void drawSettled(GraphicsContext g, Corpse corpse, double size) {
        drawPose(g, corpse, size, 0, 1);
    }

    private void drawPose(GraphicsContext g, Corpse corpse, double size, double pulse, double t) {
        var appearance = corpse.corpseAppearance();
        g.save();
        g.rotate(rotation(corpse));
        switch (appearance) {
            case FLATTENED -> g.scale(1.16 + 0.32 * pulse, 0.71 - 0.35 * pulse);
            case NORMAL -> g.rotate(23 * pulse);
            case CHARRED -> g.rotate(9 * Math.sin(8 * Math.PI * t) * (1 - t));
        }
        g.drawImage(texture(corpse),
                -size / 2, -size / 2, size, size);
        g.restore();
    }

    private static double progress(double now, double start) {
        return Math.max(0, Math.min(1, (now - start) / Corpse.DEATH_DURATION_SECONDS));
    }

    /** Closed SVG silhouettes in a 128-unit square, rasterized at double resolution. */
    private static Canvas splatter(Stain.Shape shape) {
        var canvas = new Canvas(256, 256);
        var g = canvas.getGraphicsContext2D();
        g.scale(2, 2);
        String path = switch (shape) {
            case ROUND -> "M30 39 C12 21 46 12 54 28 C73 4 111 24 101 48 "
                    + "C125 61 108 87 94 87 C93 116 55 116 47 99 C15 108 9 77 25 69 Q7 50 30 39Z";
            case OVAL -> "M24 50 C-2 31 34 29 43 38 C59 21 84 28 89 41 "
                    + "C123 34 128 61 107 68 C126 92 99 97 86 88 C74 108 45 98 40 86 "
                    + "C8 97 0 66 24 50Z";
            case STARBURST -> "M37 40 Q11 0 50 30 Q59 39 69 13 Q79 -2 78 32 "
                    + "Q78 44 109 28 Q125 25 99 52 Q93 60 116 65 Q132 74 96 76 "
                    + "Q85 78 103 106 Q106 117 76 96 Q67 89 57 116 Q45 128 46 94 "
                    + "Q45 85 18 99 Q0 104 28 74 Q37 67 12 56 Q-2 44 30 50 Q43 52 37 40Z";
            case SCATTERED -> "M32 43 C35 27 51 31 57 35 C79 13 100 35 91 48 "
                    + "C115 49 107 78 93 77 C103 103 75 106 65 92 C46 115 25 94 38 80 "
                    + "C13 86 16 56 34 59 Q27 52 32 43Z";
            case DRIPPING -> "M22 54 C10 31 40 19 51 31 C70 7 96 23 94 37 "
                    + "C116 28 123 56 104 66 L104 87 C103 101 89 98 89 87 L89 77 "
                    + "C88 69 79 71 79 81 L78 110 C77 126 58 123 59 108 L59 87 "
                    + "C58 76 49 80 49 89 C49 108 31 105 32 92 L32 78 C7 80 6 59 22 54Z";
        };
        g.setStroke(Color.web("#655024"));
        g.setFill(Color.web("#bbd842"));
        g.setLineWidth(2.4);
        g.beginPath();
        g.appendSVGPath(path);
        g.fill();
        g.stroke();
        drop(g, 19, 20, 5);
        drop(g, 111, 108, 3);
        if (shape == Stain.Shape.SCATTERED) {
            drop(g, 13, 46, 6);
            drop(g, 107, 29, 8);
            drop(g, 112, 86, 5);
            drop(g, 25, 105, 7);
            drop(g, 62, 114, 4);
        }
        g.setFill(Color.web("#f5ffac"));
        g.fillOval(41, 43, 10, 5);
        g.fillOval(36, 51, 4, 4);
        g.setFill(Color.web("#98b529"));
        g.fillOval(72, 70, 11, 7);
        g.fillOval(67, 79, 5, 4);
        return canvas;
    }

    private static void drop(GraphicsContext g, double x, double y, double r) {
        g.fillOval(x - r, y - r, 2 * r, 2 * r);
        g.strokeOval(x - r, y - r, 2 * r, 2 * r);
    }
}
