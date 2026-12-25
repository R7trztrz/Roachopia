package com.r7trztrz.roachopia.desktop.render;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.entity.CorpseAppearance;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.animation.RoachPose;
import com.r7trztrz.roachopia.desktop.animation.WorldAnimator;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.performance.FrameMetrics;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.ImageView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Paints one frame on the shared canvas without advancing simulation time.
 *
 * @author Simon Tian
 */
public final class GameRenderer {
    private final Canvas canvas;
    private final double baseSize;
    private final RoachRenderer common;
    private final DeathRenderer deaths;
    private final WorldAnimator animator;
    private final List<RoachPose> poses = new ArrayList<>();

    public GameRenderer(Canvas canvas, RoachAssets assets) throws IOException {
        this.canvas = canvas;
        baseSize = assets.rig().defaultSize();
        animator = new WorldAnimator(assets.animation());
        common = new RoachRenderer(assets, RoachAssets.COMMON);
        deaths = new DeathRenderer(common, assets.rig().forwardAngle());
    }

    /** Reuse the settled floor sprite in a mouse-transparent cargo layer above the toolbar. */
    public void configureCargo(ImageView view, Corpse corpse) {
        view.setImage(deaths.texture(corpse));
        view.setRotate(deaths.rotation(corpse));
        boolean flat = corpse.corpseAppearance() == CorpseAppearance.FLATTENED;
        view.setScaleX(flat ? 1.16 : 1);
        view.setScaleY(flat ? .71 : 1);
    }

    /** Animate a settled sprite without restoring its original ground ownership. */
    public void drawIntake(Corpse corpse, double x, double y, double scale, double spin) {
        var g = canvas.getGraphicsContext2D();
        g.save();
        try {
            g.translate(x, y);
            g.rotate(spin);
            g.scale(scale, scale);
            deaths.drawSettled(g, corpse, baseSize);
        } finally {
            g.restore();
        }
    }

    public void render(GameWorld world) {
        render(world, null);
    }

    /** Collect poses in draw order to time the whole animation pass with one clock read. */
    public void render(GameWorld world, FrameMetrics metrics) {
        var residents = world.roaches();
        poses.clear();
        animator.forEachPose(residents, (roach, pose) -> poses.add(pose));
        if (metrics != null) {
            metrics.animationComplete();
        }

        var graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, canvas.getWidth(), canvas.getHeight());
        double baseSize = world.config().baseSize();
        deaths.render(graphics, world);
        // All current spawns share the common pack. Later arrivals paint over earlier ones.
        for (int i = 0; i < residents.size(); i++) {
            var roach = residents.get(i);
            double size = baseSize * roach.attributes().sizeScale();
            common.renderAt(graphics, roach.x(), roach.y(), size, roach.heading(), poses.get(i));
        }
    }
}
