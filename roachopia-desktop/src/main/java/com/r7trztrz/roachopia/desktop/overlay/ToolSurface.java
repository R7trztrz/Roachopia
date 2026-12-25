package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.Wallet;
import com.r7trztrz.roachopia.core.simulation.GameplayTimeline;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.RoachAssets;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.canvas.Canvas;
import javafx.scene.shape.Rectangle;

import java.io.IOException;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Embeds the desktop input and rendering layers in an isolated, caller-clocked world.
 * The host supplies local pointer coordinates, without a screen robot or a global stage.
 *
 * @author Simon Tian
 */
public final class ToolSurface extends Group {
    private final Canvas canvas;
    private final ToolAssets assets;
    private final GameRenderer renderer;
    private ToolRenderer sprites;
    private CarryView carry;
    private VacuumEffects vacuum;
    private CanisterRenderer cans;
    private ToolInput input;
    private ToolController tools;
    private GameWorld world;
    private GameplayTimeline timeline;

    public ToolSurface(double width, double height, RoachAssets roaches, ToolAssets assets) throws IOException {
        this.assets = assets;
        canvas = new Canvas(width, height);
        renderer = new GameRenderer(canvas, roaches);
        setManaged(false);
        setClip(new Rectangle(width, height));
    }

    /** Retain cached character textures across seeks while replacing all mutable effects. */
    public void bind(GameWorld world, Equipment equipment, ToolCategory slot, ToolAnimations animations,
                     RandomGenerator random) {
        this.world = world;
        canvas.setCursor(null);
        sprites = new ToolRenderer(canvas, assets, animations);
        carry = new CarryView(assets, renderer, animations);
        vacuum = new VacuumEffects(canvas, renderer, animations.vacuum());
        cans = new CanisterRenderer(canvas, assets, animations.vacuum());
        tools = new ToolController(equipment, world, new Wallet(), vacuum::add);
        tools.toggle(slot);
        input = new ToolInput(tools, new ToolPointer(canvas), animations);
        timeline = new GameplayTimeline(world, tools, random, sprites::onCombatEvents,
                assets.laserSight(), sprites::onCleaningEvent);
        getChildren().setAll(canvas, carry, cans);
    }

    public void press(Point2D point) {
        input.update(point, false);
        input.press(point.getX(), point.getY(), world.gameTimeSeconds());
    }

    public void drag(Point2D point) {
        input.drag(point, false);
    }

    public void release() {
        input.release();
    }

    public void eject() {
        tools.ejectCanister();
    }

    public void advance(double seconds, Point2D point) {
        double x = tools.x();
        double y = tools.y();
        input.update(point, false);
        timeline.advance(seconds, x, y);
        double now = world.gameTimeSeconds();
        input.advance(now);
        sprites.advance(now);
        vacuum.advance(now);
    }

    public ToolFrame frame() {
        return input.frame();
    }

    public void render(boolean showTool) {
        renderer.render(world);
        cans.render(world, tools.canisterDrag().orElse(null));
        var frame = showTool ? input.frame() : new ToolFrame(null, null, false, List.of());
        vacuum.render(frame);
        sprites.render(frame, carry);
    }
}
