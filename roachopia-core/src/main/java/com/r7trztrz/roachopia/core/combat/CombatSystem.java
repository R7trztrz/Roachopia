package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Resolves attacks on the simulation thread. The caller routes ready actions by
 * type so combat never consumes a cleaning action from the shared tool queue.
 *
 * @author Simon Tian
 */
public final class CombatSystem {
    private final GameWorld world;
    private final RandomGenerator random;

    public CombatSystem(GameWorld world, RandomGenerator random) {
        this.world = Objects.requireNonNull(world, "world");
        this.random = Objects.requireNonNull(random, "random");
    }

    /** Resolve one dequeued strike at its original target, then publish events in world order. */
    public List<CombatEvent> resolveStrike(ToolController.Action action) {
        if (!(action.tool().spec() instanceof ToolSpec.StrikeSpec strike)) {
            throw new IllegalArgumentException("Expected a strike action");
        }
        if (!(action.dueSeconds() >= 0 && action.dueSeconds() <= Math.nextUp(world.gameTimeSeconds()))) {
            throw new IllegalArgumentException("Strike is not due");
        }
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
