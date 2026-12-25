package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.PlayerState;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.performance.FrameMetrics;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;

import java.util.List;
import java.util.random.RandomGenerator;

/**
 * One caller-clocked session shared by the desktop and embedded tool surfaces.
 * A repaint never samples input or advances the simulation.
 *
 * @author Simon Tian
 */
final class GameSession {
    final GameWorld world;
    final PlayerState player;
    final ToolController tools;
    final ToolInput input;
    final OverlayRenderer layers;
    private final GameplayTimeline timeline;

    GameSession(GameWorld world, PlayerState player, Canvas canvas, GameRenderer scene, ToolAssets assets,
                ToolAnimations animations, RandomGenerator random, Node... controls) {
        this.world = world;
        this.player = player;
        layers = new OverlayRenderer(canvas, scene, assets, animations);
        tools = new ToolController(player, world, layers.vacuum::add);
        input = new ToolInput(tools, new ToolPointer(canvas, controls), animations);
        timeline = new GameplayTimeline(world, tools, random, layers.sprites::onCombatEvents,
                assets.laserSight(), layers.sprites::onCleaningEvent);
    }

    void advance(double seconds, Point2D point, boolean draggingToolbar) {
        double x = tools.x();
        double y = tools.y();
        input.update(point, draggingToolbar);
        timeline.advance(seconds, x, y);
        input.advance(world.gameTimeSeconds());
        layers.advance(world.gameTimeSeconds());
    }

    void render(boolean showTool, FrameMetrics metrics) {
        var frame = showTool ? input.frame() : new ToolFrame(null, null, false, List.of());
        layers.render(world, tools, frame, metrics);
    }

    void clearDesktop() {
        input.clearDesktop();
        layers.clear();
        timeline.clearDesktop();
    }
}
