package com.r7trztrz.roachopia.core.simulation;

import com.r7trztrz.roachopia.core.cleaning.CleaningEvent;
import com.r7trztrz.roachopia.core.cleaning.CleaningSystem;
import com.r7trztrz.roachopia.core.combat.CombatEvent;
import com.r7trztrz.roachopia.core.combat.CombatSystem;
import com.r7trztrz.roachopia.core.combat.LaserSight;
import com.r7trztrz.roachopia.core.tool.ToolAction;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

/**
 * Advances the shared world clock at tool and subsystem deadlines. At each boundary,
 * continuous effects finish before committed actions, followed by scheduled combat events.
 *
 * @author Simon Tian
 */
public final class GameplayTimeline {
    private final GameWorld world;
    private final ToolController tools;
    private final CombatSystem combat;
    private final CleaningSystem cleaning;
    private final Consumer<List<CombatEvent>> combatEvents;

    public GameplayTimeline(GameWorld world, ToolController tools, RandomGenerator random,
                            Consumer<List<CombatEvent>> combatEvents, LaserSight sight) {
        this(world, tools, random, combatEvents, sight, event -> {});
    }

    public GameplayTimeline(GameWorld world, ToolController tools, RandomGenerator random,
                            Consumer<List<CombatEvent>> combatEvents, LaserSight sight,
                            Consumer<CleaningEvent> cleaningEvents) {
        this.world = Objects.requireNonNull(world);
        this.tools = Objects.requireNonNull(tools);
        this.combat = new CombatSystem(world, random, sight);
        this.cleaning = new CleaningSystem(world, cleaningEvents);
        this.combatEvents = Objects.requireNonNull(combatEvents);
    }

    private void dispatch(ToolAction action) {
        switch (action.tool().category()) {
            case COMBAT -> publish(combat.resolve(action));
            case CLEANING -> cleaning.resolve(action);
            default -> throw new IllegalArgumentException("Unexpected queued action: " + action.tool().id());
        }
    }

    private void publish(List<CombatEvent> events) {
        if (!events.isEmpty()) {
            combatEvents.accept(events);
        }
    }

    public void advance(double seconds) {
        advance(seconds, tools.x(), tools.y());
    }

    /** Interpolate the pointer once per slice so no part of a sweep is counted twice. */
    public void advance(double seconds, double fromX, double fromY) {
        if (!Double.isFinite(seconds) || seconds < 0 || !Double.isFinite(fromX) || !Double.isFinite(fromY)) {
            throw new IllegalArgumentException("Invalid frame duration or aim point");
        }
        tools.synchronizeEquipment();
        cleaning.drainMotion(tools);
        var held = tools.activeContinuousTool().orElse(null);
        double dx = tools.x() - fromX;
        double dy = tools.y() - fromY;
        double elapsed = 0;
        double startX = fromX;
        double startY = fromY;
        while (true) {
            // Drain even on zero-length frames and at the exact end of a frame.
            var ready = tools.pollReadyAction();
            if (ready.isPresent()) {
                dispatch(ready.get());
                continue;
            }
            double untilCombat = combat.secondsUntilNextEvent();
            if (untilCombat == 0) {
                publish(combat.resolveNextEvent());
                continue;
            }
            double remaining = seconds - elapsed;
            double untilIntake = tools.advanceVacuum(startX, startY, remaining);
            if (elapsed >= seconds) {
                return;
            }
            double limit = Math.min(Math.min(remaining, untilIntake),
                    Math.min(untilCombat, tools.secondsUntilNextAction()));
            double step = combat.beginSlice(tools, startX, startY, limit);
            world.update(step);
            elapsed = step == remaining ? seconds : elapsed + step;
            double fraction = elapsed / seconds;
            double endX = fromX + dx * fraction;
            double endY = fromY + dy * fraction;
            cleaning.endSlice(held, step, startX, startY, endX, endY);
            publish(combat.endSlice(endX, endY));
            startX = endX;
            startY = endY;
        }
    }

    public void clearDesktop() {
        combat.clear();
        cleaning.clear();
        tools.clearDesktop();
    }
}
