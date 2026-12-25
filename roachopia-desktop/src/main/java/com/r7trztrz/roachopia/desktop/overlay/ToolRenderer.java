package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.cleaning.CleaningEvent;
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
public final class ToolRenderer {
    private final Canvas canvas;
    private final ToolAssets assets;
    private final StrikeEffects effects;
    private final SprayEffects spray;
    private final LaserEffects laser;
    private final CleaningEffects cleaning;
    private double gameTime;

    ToolRenderer(Canvas canvas, ToolAssets assets) {
        this(canvas, assets, assets.animations());
    }

    /** A tuning session can replace animation values without reloading textures. */
    public ToolRenderer(Canvas canvas, ToolAssets assets, ToolAnimations animations) {
        this.canvas = canvas;
        this.assets = assets;
        cleaning = new CleaningEffects(animations.cleaning(), assets.visual(ToolId.CLEANING_SPRAY), assets.geometry());
        effects = new StrikeEffects(animations);
        spray = new SprayEffects(animations.spray());
        laser = new LaserEffects(assets, animations.laser());
    }

    public void onCombatEvents(List<CombatEvent> events) {
        if (!events.isEmpty() && events.get(0) instanceof CombatEvent.Beam beam) {
            laser.add(beam, events);
        } else {
            effects.add(events);
        }
    }

    public void onCleaningEvent(CleaningEvent event) {
        cleaning.add(event);
    }

    public void advance(double now) {
        cleaning.advance(now);
        gameTime = now;
        effects.advance(now);
        laser.advance(now);
    }

    public void clear() {
        cleaning.clear();
        effects.clear();
        laser.clear();
    }

    public void render(ToolFrame frame) {
        render(frame, null);
    }

    void render(ToolFrame frame, CarryView carryView) {
        if (carryView != null) {
            carryView.draw(frame, gameTime, canvas.getWidth());
        }
        cleaning.render(canvas.getGraphicsContext2D(), gameTime);
        effects.render(canvas.getGraphicsContext2D(), gameTime);
        laser.render(canvas.getGraphicsContext2D(), gameTime);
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
        if (carryView != null && carryView.isVisible()) {
            return;
        }
        if (tool == ToolId.CHAIN_STUN_GUN) {
            laser.drawWeapon(canvas.getGraphicsContext2D(), frame.position(), gameTime);
        } else if (tool != null) {
            var point = frame.position();
            draw(tool, point.getX(), point.getY(), ToolAnimations.Pose.REST, frame.active());
        }
    }

    private void draw(ToolId id, double x, double y, ToolAnimations.Pose transform, boolean active) {
        var visual = assets.visual(id);
        double width = visual.width();
        double height = visual.height();
        double left = visual.pointerOffset().x() - width * visual.hotspot().x();
        double top = visual.pointerOffset().y() - height * visual.hotspot().y();

        // Side-mounted tools face inward near the right edge. The tweezer tips also
        // straddle the top-right corner when both arms would otherwise be clipped.
        boolean mirror = visual.mirrored(x, y, canvas.getWidth());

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
            cleaning.pose(graphics, id, active, gameTime);
            graphics.translate(left + pivotX, top + pivotY);
            double rotation = visual.defaultRotation() + transform.degrees();
            if (id == ToolId.INSECTICIDE && active) {
                spray.render(graphics, gameTime, left + pivotX, top + pivotY);
                rotation += spray.shake(gameTime);
            }
            graphics.rotate(rotation);
            graphics.scale(transform.scale(), transform.scale());
            if (id == ToolId.ELECTRIC_SCRUBBER && active) {
                cleaning.spinHead(graphics, assets.image(id), width, gameTime);
                graphics.drawImage(assets.foreground(id).orElseThrow(), -pivotX, -pivotY, width, height);
            } else {
                graphics.drawImage(assets.image(id), -pivotX, -pivotY, width, height);
            }
        } finally {
            graphics.restore();
        }
    }
}
