package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.combat.CombatEvent;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;

import java.util.ArrayList;
import java.util.List;

/**
 * Brief contact flashes driven by resolved impacts, independent of the current equipment.
 *
 * @author Simon Tian
 */
final class StrikeEffects {
    private final double duration;
    private final ToolAnimations.Impact impact;
    private final List<Flash> flashes = new ArrayList<>();

    /**
     * One resolved strike, including any victims of that specific impact.
     *
     * @author Simon Tian
     */
    private record Flash(CombatEvent.Impact impact, List<CombatEvent> events) {}

    StrikeEffects(ToolAnimations animations) {
        duration = animations.impactSeconds();
        impact = animations.impact();
    }

    void add(List<CombatEvent> events) {
        if (!events.isEmpty() && events.get(0) instanceof CombatEvent.Impact impact) {
            flashes.add(new Flash(impact, events));
        }
    }

    void advance(double now) {
        flashes.removeIf(f -> Math.nextUp(now) >= f.impact().timeSeconds() + duration);
    }

    void clear() {
        flashes.clear();
    }

    void render(GraphicsContext g, double now) {
        for (var flash : flashes) {
            var action = flash.impact().action();
            double age = Math.max(0, now - flash.impact().timeSeconds());
            double progress = Math.min(1, age / duration);
            g.save();
            try {
                g.translate(action.x(), action.y());
                g.setGlobalAlpha(g.getGlobalAlpha() * (1 - progress));
                g.setLineCap(StrokeLineCap.ROUND);
                g.beginPath();
                if (action.tool().id() == ToolId.ELECTRIC_SWATTER) {
                    int phase = (int) (age / impact.flickerSeconds());
                    for (var event : flash.events()) {
                        if (event instanceof CombatEvent.Killed killed) {
                            var corpse = killed.result().corpse();
                            arc(g, corpse.x() - action.x(), corpse.y() - action.y(), phase++);
                        }
                    }
                    for (int i = 0; i < impact.arcs(); i++) {
                        double angle = i * Math.PI * 2 / impact.arcs() + .3;
                        arc(g, impact.arcRadius() * Math.cos(angle), impact.arcRadius() * Math.sin(angle), phase + i);
                    }
                    stroke(g, Color.DODGERBLUE, Color.LIGHTCYAN);
                } else {
                    double radius = impact.startRadius() + impact.expansion() * progress;
                    for (int i = 0; i < impact.sparks(); i++) {
                        double angle = i * Math.PI * 2 / impact.sparks();
                        double x = Math.cos(angle);
                        double y = Math.sin(angle);
                        g.moveTo(x * radius, y * radius);
                        g.lineTo(x * (radius + impact.sparkLength()), y * (radius + impact.sparkLength()));
                    }
                    stroke(g, Color.DARKORANGE, Color.LEMONCHIFFON);
                }
            } finally {
                g.beginPath();
                g.restore();
            }
        }
    }

    /** Displace interior points only, keeping both ends attached as the arc flickers. */
    private static void arc(GraphicsContext g, double x, double y, int phase) {
        g.moveTo(0, 0);
        for (int i = 1; i < 5; i++) {
            double offset = .16 * Math.sin(phase * 7.9 + i * 2.7);
            g.lineTo(x * i / 5 - y * offset, y * i / 5 + x * offset);
        }
        g.lineTo(x, y);
    }

    private static void stroke(GraphicsContext g, Color edge, Color core) {
        g.setStroke(edge);
        g.setLineWidth(4);
        g.stroke();
        g.setStroke(core);
        g.setLineWidth(2);
        g.stroke();
    }
}
