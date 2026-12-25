package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.collection.Intake;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.render.GameRenderer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws suction and the current load independently of the simulation's intake deadlines.
 * Bodies already belong to the vacuum while their sprites are still in flight.
 *
 * @author Simon Tian
 */
final class VacuumEffects {
    private static final Color MINT = Color.web("#54ae9d");
    private static final Color NORMAL = Color.web("#245c50");
    private static final Color FULL = Color.web("#994c27");
    private static final Font FONT = Font.font("Segoe UI", FontWeight.BOLD, 13);
    private final List<Intake> flights = new ArrayList<>();
    private final ToolAnimations.Vacuum animation;
    private final GameRenderer renderer;
    private final Canvas canvas;
    private double now;

    VacuumEffects(Canvas canvas, GameRenderer renderer, ToolAnimations.Vacuum animation) {
        this.canvas = canvas;
        this.renderer = renderer;
        this.animation = animation;
    }

    void add(Intake intake) {
        flights.add(intake);
    }

    void clear() {
        flights.clear();
    }

    void advance(double time) {
        now = time;
        flights.removeIf(event -> now - event.timeSeconds() >= animation.travelSeconds());
    }

    void render(ToolFrame frame) {
        boolean equipped = frame.followingTool() != null && frame.vacuumCapacity() > 0;
        if (!equipped && flights.isEmpty()) {
            return;
        }
        var g = canvas.getGraphicsContext2D();
        g.save();
        try {
            boolean full = frame.vacuumLoad() >= frame.vacuumCapacity();
            if (equipped && frame.active() && !full) {
                airflow(g, frame.position().getX(), frame.position().getY());
            }
            for (var event : flights) {
                double t = Math.max(0, (now - event.timeSeconds()) / animation.travelSeconds());
                boolean follow = event.tool() == frame.followingTool();
                double endX = follow ? frame.position().getX() : event.x();
                double endY = follow ? frame.position().getY() : event.y();
                var body = event.corpse();
                double k = t * t;
                renderer.drawIntake(body, body.x() + (endX - body.x()) * k,
                        body.y() + (endY - body.y()) * k, 1 - t, t * animation.spinDegrees());
            }
            if (equipped) {
                double x = Math.max(34, Math.min(canvas.getWidth() - 34, frame.position().getX()));
                double y = frame.position().getY() + 34;
                if (y > canvas.getHeight() - 16) {
                    y -= 68;
                    x = Math.max(34, x - 36);
                }
                g.setFill(full ? FULL : NORMAL);
                g.fillRoundRect(x - 31, y - 12, 62, 24, 18, 18);
                g.setFill(Color.WHITE);
                g.setFont(FONT);
                g.setTextAlign(TextAlignment.CENTER);
                g.fillText(frame.vacuumLoad() + " / " + frame.vacuumCapacity(), x, y + 5);
            }
        } finally {
            g.restore();
        }
    }

    private void airflow(GraphicsContext g, double x, double y) {
        g.setLineWidth(2.5);
        g.setLineCap(StrokeLineCap.ROUND);
        for (int i = 0; i < 22; i++) {
            double t = (now / animation.flowSeconds() + i * .618) % 1;
            double a = i * 2.4 + 1.65 * t;
            double r = animation.flowRadius() * (1 - t);
            g.setStroke(i % 2 == 0 ? MINT : Color.WHITE);
            g.strokeLine(x + Math.cos(a) * r, y + Math.sin(a) * r,
                    x + Math.cos(a + .13) * r * .77, y + Math.sin(a + .13) * r * .77);
        }
    }
}
