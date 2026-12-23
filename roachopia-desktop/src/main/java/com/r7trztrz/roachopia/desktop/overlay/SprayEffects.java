package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/**
 * Samples the spray at the nozzle in local coordinates, sharing the can's mirror transform.
 *
 * @author Simon Tian
 */
final class SprayEffects {
    private static final Color MIST = Color.web("#fafbe799");
    private static final Color MIST_GREEN = Color.web("#96d19e99");
    private final ToolAnimations.Spray spray;

    SprayEffects(ToolAnimations.Spray spray) {
        this.spray = spray;
    }

    double shake(double gameTime) {
        return Math.sin(gameTime * spray.shakeRate()) * spray.shakeDegrees();
    }

    void render(GraphicsContext g, double gameTime, double offsetX, double offsetY) {
        for (int i = 0; i < spray.particles(); i++) {
            double t = (gameTime / spray.travelSeconds() + i * .618033989) % 1;
            double radius = spray.initialRadius() + spray.growth() * t;
            double dx = -2 * offsetX * t;
            double dy = (-2 * offsetY + Math.sin(i * 41) * spray.spread()) * t;
            g.setFill(i % 3 == 0 ? MIST_GREEN : MIST);
            g.fillOval(dx - radius, dy - radius, 2 * radius, 2 * radius);
        }
    }
}
