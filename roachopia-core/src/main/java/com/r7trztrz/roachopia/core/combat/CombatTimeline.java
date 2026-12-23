package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolController.Action;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

/**
 * Advances the simulation once per frame, splitting at committed actions and lethal doses.
 * Continuous damage up to a boundary precedes discrete actions at that same instant.
 *
 * @author Simon Tian
 */
public final class CombatTimeline {
    private final GameWorld world;
    private final ToolController tools;
    private final CombatSystem combat;
    private final InsecticideSystem spray;
    private final Consumer<List<CombatEvent>> events;
    private final Consumer<Action> lightning;
    private final Consumer<Action> cleaningSpray;

    public CombatTimeline(GameWorld world, ToolController tools, RandomGenerator random,
                          Consumer<List<CombatEvent>> events) {
        this(world, tools, random, events, CombatTimeline::unavailable, CombatTimeline::unavailable);
    }

    public CombatTimeline(GameWorld world, ToolController tools, RandomGenerator random,
                          Consumer<List<CombatEvent>> events, Consumer<Action> lightning,
                          Consumer<Action> cleaningSpray) {
        this.world = Objects.requireNonNull(world);
        this.tools = Objects.requireNonNull(tools);
        this.combat = new CombatSystem(world, random);
        this.spray = new InsecticideSystem(world);
        this.events = Objects.requireNonNull(events);
        this.lightning = Objects.requireNonNull(lightning);
        this.cleaningSpray = Objects.requireNonNull(cleaningSpray);
    }

    /** The desktop keeps unsupported tools disabled until their handlers are installed. */
    private static void unavailable(Action action) {
        System.getLogger(CombatTimeline.class.getName()).log(System.Logger.Level.WARNING,
                "No handler installed for {0}", action.tool().id());
    }

    private void dispatch(Action action) {
        var spec = action.tool().spec();
        if (spec instanceof ToolSpec.StrikeSpec) {
            events.accept(combat.resolveStrike(action));
        } else if (spec instanceof ToolSpec.ChainLightningSpec) {
            lightning.accept(action);
        } else if (spec instanceof ToolSpec.SprayCleanSpec) {
            cleaningSpray.accept(action);
        } else {
            throw new IllegalArgumentException("Unexpected queued action: " + action.tool().id());
        }
    }

    public void advance(double seconds) {
        advance(seconds, tools.x(), tools.y());
    }

    /** Interpolate from the last sample to the current aim without replaying the whole sweep per slice. */
    public void advance(double seconds, double fromX, double fromY) {
        if (!Double.isFinite(seconds) || seconds < 0 || !Double.isFinite(fromX) || !Double.isFinite(fromY)) {
            throw new IllegalArgumentException("Invalid frame duration or aim point");
        }
        double dx = tools.x() - fromX;
        double dy = tools.y() - fromY;
        double elapsed = 0;
        while (true) {
            var ready = tools.pollReadyAction();
            if (ready.isPresent()) {
                dispatch(ready.get());
                continue;
            }
            if (elapsed >= seconds) {
                return;
            }
            double fraction = elapsed / seconds;
            double remaining = seconds - elapsed;
            double step = Math.min(remaining, tools.secondsUntilNextAction());
            step = spray.beginSlice(tools, fromX + dx * fraction, fromY + dy * fraction, step);
            world.update(step);
            elapsed = step == remaining ? seconds : elapsed + step;
            fraction = elapsed / seconds;
            var deaths = spray.endSlice(fromX + dx * fraction, fromY + dy * fraction);
            if (!deaths.isEmpty()) {
                events.accept(deaths);
            }
        }
    }

    public void clearDesktop() {
        spray.clear();
        tools.clearDesktop();
    }
}
