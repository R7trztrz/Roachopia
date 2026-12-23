package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.combat.CombatEvent;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import javafx.scene.canvas.Canvas;

import java.util.List;

/**
 * Composes tool sprites and effects above the world. Drawing never consumes input,
 * changes a cooldown or advances the simulation.
 *
 * @author Simon Tian
 */
final class ToolRenderer {
    private final Canvas canvas;
    private final ToolAssets assets;
    private final StrikeEffects effects;
    private final SprayEffects spray;
    private double gameTime;

    ToolRenderer(Canvas canvas, ToolAssets assets) {
        this.canvas = canvas;
        this.assets = assets;
        effects = new StrikeEffects(assets.animations().impactSeconds());
        spray = new SprayEffects(assets.animations().spray());
    }

    void showImpact(List<CombatEvent> events) {
        effects.add(events);
    }

    void advance(double now) {
        gameTime = now;
        effects.advance(now);
    }

    void clear() {
        effects.clear();
    }

    void render(ToolInput.Frame frame) {
        effects.render(canvas.getGraphicsContext2D(), gameTime);
        for (var strike : frame.strikes()) {
            double elapsed = gameTime - strike.start();
            // Match the simulation clock tolerance at the impact boundary.
            if (Math.nextUp(gameTime) >= strike.start() + strike.delay()) {
                elapsed = Math.max(elapsed, strike.delay());
            }
            var pose = strike.animation().sample(elapsed, strike.delay());
            draw(strike.id(), strike.target().getX(), strike.target().getY(), pose, false);
        }
        var tool = frame.followingTool();
        if (tool != null) {
            var point = frame.position();
            draw(tool, point.getX(), point.getY(), ToolAnimations.Pose.REST, frame.spraying());
        }
    }

    private void draw(ToolId id, double x, double y, ToolAnimations.Pose transform, boolean spraying) {
        var visual = assets.visual(id);
        double width = visual.width();
        double height = visual.height();
        double left = visual.pointerOffset().x() - width * visual.hotspot().x();
        double top = visual.pointerOffset().y() - height * visual.hotspot().y();

        // Side-mounted tools face inward near the right edge. The tweezer tips also
        // straddle the top-right corner when both arms would otherwise be clipped.
        boolean sideMounted = left >= 0 && x + left + width > canvas.getWidth();
        boolean tightCorner = x + left > canvas.getWidth() - width / 4
                && y + top + height < height / 4;
        boolean mirror = x > canvas.getWidth() / 2 && (sideMounted || tightCorner);

        // Keep a below-target weapon visible without shifting the actual aim point.
        if (top >= 0) {
            top = Math.min(top, canvas.getHeight() - y - height / 2);
        }
        double pivotX = width * visual.rotationPivot().x();
        double pivotY = height * visual.rotationPivot().y();
        var graphics = canvas.getGraphicsContext2D();
        graphics.save();
        try {
            graphics.translate(x, y - transform.lift());
            if (mirror) {
                graphics.scale(-1, 1);
            }
            graphics.translate(left + pivotX, top + pivotY);
            double rotation = visual.defaultRotation() + transform.degrees();
            if (id == ToolId.INSECTICIDE && spraying) {
                spray.render(graphics, gameTime, left + pivotX, top + pivotY);
                rotation += spray.shake(gameTime);
            }
            graphics.rotate(rotation);
            graphics.scale(transform.scale(), transform.scale());
            graphics.drawImage(assets.image(id), -pivotX, -pivotY, width, height);
        } finally {
            graphics.restore();
        }
    }
}
