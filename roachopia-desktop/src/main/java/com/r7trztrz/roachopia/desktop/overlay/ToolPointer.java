package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.combat.CombatEvent;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.asset.ToolAssets;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the selected tool on the shared canvas, leaving native cursors on overlay controls.
 * The canvas and controls share the same parent, and positions are in logical pixels.
 *
 * @author Simon Tian
 */
final class ToolPointer {
    private final Canvas canvas;
    private final ToolAssets assets;
    private final Node[] controls;
    private double x;
    private double y;
    private ToolId visibleTool;
    private final List<Strike> strikes = new ArrayList<>();
    private final StrikeEffects effects;
    private static final Color MIST = Color.web("#fafbe799");
    private static final Color MIST_GREEN = Color.web("#96d19e99");
    private double gameTime;
    private boolean spraying;

    /**
     * The committed animation survives pointer cancellation and tool changes.
     *
     * @author Simon Tian
     */
    private record Strike(ToolId id, double x, double y, double start, double delay,
                          ToolAnimations.Strike animation) {
    }

    ToolPointer(Canvas canvas, ToolAssets assets, Node... controls) {
        this.canvas = canvas;
        this.assets = assets;
        effects = new StrikeEffects(assets.animations().impactSeconds());
        this.controls = controls.clone();
    }

    boolean press(ToolController tools, double x, double y, double now) {
        var tool = tools.selectedTool().orElse(null);
        if (tool != null && tool.spec() instanceof ToolSpec.SprayAttackSpec) {
            return tools.press(x, y);
        }
        if (tool == null || !(tool.spec() instanceof ToolSpec.StrikeSpec spec)) {
            return false;
        }
        var animation = assets.animations().strikes().get(tool.id());
        if (animation == null || !tools.press(x, y)) {
            return false;
        }
        strikes.add(new Strike(tool.id(), x, y, now, spec.impactDelaySeconds(), animation));
        gameTime = now;
        return true;
    }

    void showImpact(List<CombatEvent> events) {
        effects.add(events);
    }

    void advanceStrike(double now) {
        gameTime = now;
        strikes.removeIf(s -> Math.nextUp(now) >= s.start() + s.delay() + s.animation().recoverySeconds());
        effects.advance(now);
    }

    void cancelStrike() {
        strikes.clear();
        effects.clear();
    }

    private Strike activeStrike(ToolId id) {
        for (var strike : strikes) {
            if (strike.id() == id) {
                return strike;
            }
        }
        return null;
    }

    /** Use the same sample as the world, including when the pointer has stopped moving. */
    void update(ToolController tools, Point2D position, boolean draggingToolbar) {
        var selected = tools.selectedTool();
        spraying = tools.activeContinuousTool().filter(tool -> tool.id() == ToolId.INSECTICIDE).isPresent();
        if (selected.isEmpty() || position == null || draggingToolbar
                || position.getX() < 0 || position.getX() >= canvas.getWidth()
                || position.getY() < 0 || position.getY() >= canvas.getHeight()) {
            stopAtBoundary(tools);
            return;
        }
        x = position.getX();
        y = position.getY();
        var strike = activeStrike(selected.get().id());
        if (strike != null) {
            // Keep diagnostic guides at the locked action point while the mouse moves freely.
            tools.moveTo(strike.x(), strike.y());
        } else {
            tools.moveTo(x, y);
        }
        Point2D parentPoint = canvas.localToParent(position);
        for (var control : controls) {
            if (control.isVisible() && !control.isMouseTransparent()
                    && control.contains(control.parentToLocal(parentPoint))) {
                stopAtBoundary(tools);
                return;
            }
        }
        visibleTool = selected.get().id();
        canvas.setCursor(Cursor.NONE);
    }

    /** A fresh press is required after leaving the playfield or crossing a control. */
    private void stopAtBoundary(ToolController tools) {
        if (spraying) {
            tools.release();
        }
        clear();
    }

    boolean isVisible() {
        return visibleTool != null;
    }

    /** Report whether a paused canvas needs repainting to remove the last tool image. */
    boolean clear() {
        spraying = false;
        if (visibleTool == null) {
            return false;
        }
        visibleTool = null;
        canvas.setCursor(null);
        return true;
    }

    /** Draw above the world, allowing the texture to clip naturally at the playfield edges. */
    void render() {
        effects.render(canvas.getGraphicsContext2D(), gameTime);
        for (var strike : strikes) {
            double elapsed = gameTime - strike.start();
            // Use the same clock tolerance as the action queue at the impact boundary.
            if (Math.nextUp(gameTime) >= strike.start() + strike.delay()) {
                elapsed = Math.max(elapsed, strike.delay());
            }
            draw(strike.id(), strike.x(), strike.y(), strike.animation().sample(elapsed, strike.delay()));
        }
        if (visibleTool != null && activeStrike(visibleTool) == null) {
            draw(visibleTool, x, y, ToolAnimations.Pose.REST);
        }
    }

    private void draw(ToolId id, double x, double y, ToolAnimations.Pose transform) {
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
                var spray = assets.animations().spray();
                drawMist(graphics, spray, left + pivotX, top + pivotY);
                rotation += Math.sin(gameTime * 44) * spray.shakeDegrees();
            }
            graphics.rotate(rotation);
            graphics.scale(transform.scale(), transform.scale());
            graphics.drawImage(assets.image(id), -pivotX, -pivotY, width, height);
        } finally {
            graphics.restore();
        }
    }

    /** The pivot is the nozzle. Reflect the mist and can together at the right edge. */
    private void drawMist(GraphicsContext g, ToolAnimations.Spray spray, double offsetX, double offsetY) {
        for (int i = 0; i < spray.particles(); i++) {
            double t = (gameTime / spray.travelSeconds() + i * .618033989) % 1;
            double radius = 2 + 13 * t;
            double dx = -2 * offsetX * t;
            double dy = (-2 * offsetY + Math.sin(i * 41) * spray.spread()) * t;
            g.setFill(i % 3 == 0 ? MIST_GREEN : MIST);
            g.fillOval(dx - radius, dy - radius, 2 * radius, 2 * radius);
        }
    }
}
