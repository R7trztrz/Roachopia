package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.tool.ToolAction;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Coordinates strikes, continuous damage and scheduled attacks on the simulation thread.
 * Only the shared gameplay timeline advances the world clock.
 *
 * @author Simon Tian
 */
public final class CombatSystem {
    private final GameWorld world;
    private final RandomGenerator random;
    private final InsecticideSystem spray;
    private final ChainLightningSystem lightning;

    public CombatSystem(GameWorld world, RandomGenerator random, LaserSight sight) {
        this.world = Objects.requireNonNull(world, "world");
        this.random = Objects.requireNonNull(random, "random");
        spray = new InsecticideSystem(world);
        lightning = new ChainLightningSystem(world, Objects.requireNonNull(sight, "sight"));
    }

    /** Resolve a committed combat action at its original aim point. */
    public List<CombatEvent> resolve(ToolAction action) {
        if (action.dueSeconds() > Math.nextUp(world.gameTimeSeconds())) {
            throw new IllegalArgumentException("Combat action is not due");
        }
        if (action.tool().spec() instanceof ToolSpec.StrikeSpec strike) {
            return resolveStrike(action, strike);
        }
        if (action.tool().spec() instanceof ToolSpec.ChainLightningSpec) {
            return lightning.fire(action);
        }
        throw new IllegalArgumentException("Unexpected combat action: " + action.tool().id());
    }

    public double secondsUntilNextEvent() {
        return lightning.secondsUntilJump();
    }

    /** A scheduled attack can expire without finding another target. */
    public List<CombatEvent> resolveNextEvent() {
        if (secondsUntilNextEvent() != 0) {
            throw new IllegalStateException("No combat event is due");
        }
        return lightning.jump();
    }

    /** Capture starting positions and shorten the slice at the earliest lethal dose. */
    public double beginSlice(ToolController tools, double x, double y, double limit) {
        return spray.beginSlice(tools, x, y, limit);
    }

    /** Settle contact after the world has moved, before dispatching newly due actions. */
    public List<CombatEvent> endSlice(double x, double y) {
        return spray.endSlice(x, y);
    }

    public void clear() {
        lightning.clear();
        spray.clear();
    }

    private List<CombatEvent> resolveStrike(ToolAction action, ToolSpec.StrikeSpec strike) {
        var targets = HitDetection.inRange(world, action.x(), action.y(), strike.radius());
        var events = new ArrayList<CombatEvent>(targets.size() + 1);
        events.add(new CombatEvent.Impact(action, world.gameTimeSeconds()));
        for (var target : targets) {
            double chance = strike.splatterProbability();
            boolean splattered = chance == 1 || (chance > 0 && random.nextDouble() < chance);
            world.killRoach(target.id(), action.tool().id(), splattered)
                    .ifPresent(death -> events.add(new CombatEvent.Killed(death)));
        }
        // Only survivors react, even if the strike missed every target.
        for (var survivor : HitDetection.inRange(world, action.x(), action.y(), strike.startleRadius())) {
            survivor.startleFromImpact(action.x(), action.y());
        }
        return List.copyOf(events);
    }
}
