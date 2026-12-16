package com.r7trztrz.roachopia.desktop.render;

import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.animation.WorldAnimator;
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
    private final WorldAnimator animator;

    public GameRenderer(Canvas canvas, RoachAssets assets) throws IOException {
        this.canvas = canvas;
        animator = new WorldAnimator(assets.animation());
        common = new RoachRenderer(assets, RoachAssets.COMMON);
    }

    public void render(GameWorld world) {
        var graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, canvas.getWidth(), canvas.getHeight());
        double baseSize = world.config().baseSize();
        // All current spawns share the common pack. Later arrivals paint over earlier ones.
        animator.forEachPose(world.roaches(), (roach, pose) -> {
            double size = baseSize * roach.attributes().sizeScale();
            common.renderAt(graphics, roach.x(), roach.y(), size, roach.heading(), pose);
        });
    }
}
