package com.r7trztrz.roachopia.desktop.render;

import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import javafx.scene.canvas.Canvas;

import java.io.IOException;

/**
 * Paints one frame on the shared canvas without advancing simulation time.
 *
 * @author Simon Tian
 */
public final class GameRenderer {
    private final Canvas canvas;
    private final RoachRenderer common;

    public GameRenderer(Canvas canvas, RoachAssets assets) throws IOException {
        this.canvas = canvas;
        common = new RoachRenderer(assets, RoachAssets.COMMON);
    }

    public void render(GameWorld world) {
        var graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, canvas.getWidth(), canvas.getHeight());
        double baseSize = world.config().baseSize();
        // All current spawns share the common pack. Later arrivals paint over earlier ones.
        for (var roach : world.roaches()) {
            double size = baseSize * roach.attributes().sizeScale();
            common.renderAt(graphics, roach.x(), roach.y(), size, roach.heading());
        }
    }
}
