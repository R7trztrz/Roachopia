package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.cleaning.CleaningEvent;
import com.r7trztrz.roachopia.core.cleaning.CleaningSystem;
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
    private final ChainLightningSystem lightning;
    private final CleaningSystem cleaning;

    public CombatTimeline(GameWorld world, ToolController tools, RandomGenerator random,
                          Consumer<List<CombatEvent>> events, LaserSight sight) {
        this(world, tools, random, events, sight, event -> {});
    }

    public CombatTimeline(GameWorld world, ToolController tools, RandomGenerator random,
                          Consumer<List<CombatEvent>> events, LaserSight sight,
                          Consumer<CleaningEvent> cleaningEvents) {
        this.world = Objects.requireNonNull(world);
        this.tools = Objects.requireNonNull(tools);
        this.combat = new CombatSystem(world, random);
        this.spray = new InsecticideSystem(world);
        this.events = Objects.requireNonNull(events);
        this.lightning = new ChainLightningSystem(world, Objects.requireNonNull(sight));
        this.cleaning = new CleaningSystem(world, cleaningEvents);
    }

    private void dispatch(Action action) {
        var spec = action.tool().spec();
        if (spec instanceof ToolSpec.StrikeSpec) {
            events.accept(combat.resolveStrike(action));
        } else if (spec instanceof ToolSpec.ChainLightningSpec) {
            events.accept(lightning.fire(action));
        } else if (spec instanceof ToolSpec.SprayCleanSpec cleaner) {
            cleaning.spray(action.x(), action.y(), cleaner);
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
        tools.synchronizeEquipment();
        cleaning.drainMotion(tools);
        var held = tools.activeContinuousTool().orElse(null);
        double dx = tools.x() - fromX;
        double dy = tools.y() - fromY;
        double elapsed = 0;
        while (true) {
            var ready = tools.pollReadyAction();
            if (ready.isPresent()) {
                dispatch(ready.get());
                continue;
            }
            // A committed action at the same instant takes precedence over a jump.
            double untilJump = lightning.secondsUntilJump();
            if (untilJump == 0) {
                var link = lightning.jump();
                if (!link.isEmpty()) {
                    events.accept(link);
                }
                continue;
            }
            if (elapsed >= seconds) {
                return;
            }
            double fraction = elapsed / seconds;
            double remaining = seconds - elapsed;
            double step = Math.min(remaining, Math.min(untilJump, tools.secondsUntilNextAction()));
            step = spray.beginSlice(tools, fromX + dx * fraction, fromY + dy * fraction, step);
            double startX = fromX + dx * fraction;
            double startY = fromY + dy * fraction;
            world.update(step);
            elapsed = step == remaining ? seconds : elapsed + step;
            fraction = elapsed / seconds;
            if (held != null && held.spec() instanceof ToolSpec.ScrubSpec scrub) {
                cleaning.scrub(scrub, step, startX, startY, fromX + dx * fraction, fromY + dy * fraction);
            }
            var deaths = spray.endSlice(fromX + dx * fraction, fromY + dy * fraction);
            if (!deaths.isEmpty()) {
                events.accept(deaths);
            }
        }
    }

    public void clearDesktop() {
        lightning.clear();
        spray.clear();
        cleaning.clear();
        tools.clearDesktop();
    }
}
