package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.Wallet;
import com.r7trztrz.roachopia.core.economy.PlayerState;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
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
    private GameSession session;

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
        canvas.setCursor(null);
        session = new GameSession(world, new PlayerState(equipment, new Wallet()), canvas, renderer,
                assets, animations, random);
        session.tools.toggle(slot);
        getChildren().setAll(canvas, session.layers.carry, session.layers.cans);
    }

    public void press(Point2D point) {
        session.input.update(point, false);
        session.input.press(point.getX(), point.getY(), session.world.gameTimeSeconds());
    }

    public void drag(Point2D point) {
        session.input.drag(point, false);
    }

    public void release() {
        session.input.release();
    }

    public void eject() {
        session.tools.ejectCanister();
    }

    public void advance(double seconds, Point2D point) {
        session.advance(seconds, point, false);
    }

    public ToolFrame frame() {
        return session.input.frame();
    }

    public void render(boolean showTool) {
        session.render(showTool, null);
    }
}
