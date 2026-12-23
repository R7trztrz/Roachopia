package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.overlay.ToolFrame;
import com.r7trztrz.roachopia.desktop.overlay.ToolRenderer;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import javafx.geometry.Point2D;
import javafx.scene.canvas.Canvas;

import java.io.IOException;
import java.util.List;
import java.util.Random;

/**
 * An isolated, seekable combat scene. Backward seeks replay the same setup and
 * seeded rolls. The production timeline owns all hit and death decisions.
 *
 * @author Simon Tian
 */
final class CombatPreview {
    static final double FIRE = .15;
    private static final double WARMUP = .001;
    private static final double WIDTH = 480;
    private static final double HEIGHT = 300;
    private static final double SPRAY_HOLD = .85;
    private final ToolCatalog catalog = ToolCatalogLoader.load();
    private final ToolAssets assets = new ToolAssets();
    private final Canvas canvas;
    private final GameRenderer scene;
    private ToolRenderer renderer;
    private ToolId id;
    private ToolAnimations animations;
    private GameWorld world;
    private GameplayTimeline timeline;
    private ToolController controller;
    private Point2D aim;
    private double time;
    private boolean fired;
    private boolean released;
    private boolean miss;
    private boolean showTool = true;
    private double zoom = 1;

    CombatPreview(Canvas canvas, RoachAssets roaches) throws IOException {
        this.canvas = canvas;
        scene = new GameRenderer(canvas, roaches);
    }

    ToolAnimations defaults() {
        return assets.animations();
    }

    double configure(ToolId id, ToolAnimations animations, boolean miss) {
        this.id = id;
        this.animations = animations;
        this.miss = miss;
        renderer = new ToolRenderer(canvas, assets, animations);
        reset();
        var spec = catalog.get(id).spec();
        double tail;
        if (spec instanceof ToolSpec.StrikeSpec strike) {
            tail = strike.impactDelaySeconds() + Math.max(animations.strikes().get(id).recoverySeconds(),
                    Math.max(animations.impactSeconds(), Corpse.DEATH_DURATION_SECONDS));
        } else if (spec instanceof ToolSpec.ChainLightningSpec chain) {
            var laser = animations.laser();
            double lastFlash = Math.max(laser.flashSeconds(), laser.arcSeconds());
            tail = Math.max(Math.max(laser.beamSeconds(), laser.recoilSeconds()),
                    3 * chain.bounceIntervalSeconds() + Math.max(Corpse.DEATH_DURATION_SECONDS, lastFlash));
        } else {
            tail = SPRAY_HOLD;
        }
        return FIRE + tail + .25;
    }

    private void reset() {
        time = 0;
        fired = released = false;
        world = new GameWorld(WIDTH, HEIGHT, GameWorldConfig.DEFAULT, new Random(7));
        var equipment = new Equipment(catalog);
        for (var tool : catalog.toolsIn(ToolCategory.COMBAT)) {
            if (!equipment.owns(tool.id())) {
                equipment.unlock(tool.id());
            }
            if (tool.id() == id) {
                break;
            }
        }
        controller = new ToolController(equipment, world);
        controller.toggle(ToolCategory.COMBAT);
        renderer.clear();
        timeline = new GameplayTimeline(world, controller, new Random(1), renderer::onCombatEvents, assets.laserSight());
        boolean gun = id == ToolId.CHAIN_STUN_GUN;
        aim = new Point2D(gun ? 200 : 240, 150);
        if (miss) {
            target(100, 230);
        } else if (gun) {
            target(140, 126);
            target(80, 210);
            target(210, 238);
            target(350, 250);
        } else if (id == ToolId.ELECTRIC_SWATTER) {
            target(202, 147);
            target(278, 153);
        } else {
            target(240, 150);
        }
        // Complete entry first so all reference targets remain stationary.
        world.update(WARMUP);
        world.roaches().forEach(roach -> roach.stopWalking());
    }

    private void target(double x, double y) {
        world.spawnRoach().orElseThrow().reposition(
                x - RoachAttributes.DEFAULT.walkSpeed() * WARMUP, y, 0);
    }

    void seek(double seconds) {
        if (seconds < time) {
            reset();
        }
        if (!fired && seconds >= FIRE) {
            timeline.advance(FIRE - time);
            time = FIRE;
            controller.press(aim.getX(), aim.getY());
            fired = true;
        }
        if (id == ToolId.INSECTICIDE && !released && seconds >= FIRE + SPRAY_HOLD) {
            timeline.advance(FIRE + SPRAY_HOLD - time);
            time = FIRE + SPRAY_HOLD;
            controller.release();
            released = true;
        }
        timeline.advance(seconds - time);
        time = seconds;
        renderer.advance(world.gameTimeSeconds());
    }

    int kills() {
        return world.corpses().size();
    }

    void view(double zoom, boolean showTool) {
        this.zoom = zoom;
        this.showTool = showTool;
    }

    private ToolFrame frame() {
        if (!showTool) {
            return new ToolFrame(null, null, false, List.of());
        }
        if (fired && catalog.get(id).spec() instanceof ToolSpec.StrikeSpec strike) {
            var pose = new ToolFrame.Strike(id, aim, FIRE + WARMUP, strike.impactDelaySeconds(),
                    animations.strikes().get(id));
            if (!pose.finished(world.gameTimeSeconds())) {
                return new ToolFrame(null, aim, false, List.of(pose));
            }
            // Hide the resting tool so the settled corpse remains visible.
            return new ToolFrame(null, null, false, List.of());
        }
        return new ToolFrame(id, aim, id == ToolId.INSECTICIDE && fired && !released, List.of());
    }

    void render() {
        var g = canvas.getGraphicsContext2D();
        double scale = Math.min(canvas.getWidth() / WIDTH, canvas.getHeight() / HEIGHT) * zoom;
        g.save();
        try {
            g.translate((canvas.getWidth() - WIDTH * scale) / 2, (canvas.getHeight() - HEIGHT * scale) / 2);
            g.scale(scale, scale);
            scene.render(world);
            renderer.render(frame());
        } finally {
            g.restore();
        }
    }
}
