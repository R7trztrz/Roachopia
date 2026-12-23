package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec.ChainLightningSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Commits the initial ray once and searches live targets only when each bounce is due.
 * Killed targets leave the live population immediately, including overlapping targets.
 *
 * @author Simon Tian
 */
final class ChainLightningSystem {
    private final GameWorld world;
    private final LaserSight sight;
    private final PriorityQueue<Jump> pending = new PriorityQueue<>(Comparator.comparingDouble(Jump::due));

    /**
     * Only the previous contact position survives. Dead bodies can be collected independently.
     *
     * @author Simon Tian
     */
    private record Jump(ChainLightningSpec spec, double fired, int index, double x, double y) {
        double due() {
            return fired + index * spec.bounceIntervalSeconds();
        }
    }

    ChainLightningSystem(GameWorld world, LaserSight sight) {
        this.world = world;
        this.sight = sight;
    }

    List<CombatEvent> fire(ToolController.Action action) {
        var muzzle = sight.at(action.x(), action.y(), world.width(), world.height());
        var ray = HitDetection.traceRay(world, muzzle.x(), muzzle.y(), action.x(), action.y());
        double now = world.gameTimeSeconds();
        var beam = new CombatEvent.Beam(muzzle.x(), muzzle.y(), ray.x(), ray.y(), 0, now);
        if (ray.target().isEmpty()) {
            return List.of(beam);
        }
        return hit(beam, ray.target().get(), (ChainLightningSpec) action.tool().spec(), now);
    }

    double secondsUntilJump() {
        if (pending.isEmpty()) {
            return Double.POSITIVE_INFINITY;
        }
        double due = pending.peek().due();
        return due <= Math.nextUp(world.gameTimeSeconds()) ? 0 : due - world.gameTimeSeconds();
    }

    List<CombatEvent> jump() {
        var jump = pending.remove();
        var nearest = HitDetection.nearest(world, jump.x(), jump.y(), jump.spec().chainRadius(), r -> true);
        if (nearest.isEmpty()) {
            return List.of();
        }
        var target = nearest.get();
        var beam = new CombatEvent.Beam(jump.x(), jump.y(), target.x(), target.y(),
                jump.index(), world.gameTimeSeconds());
        return hit(beam, target, jump.spec(), jump.fired());
    }

    private List<CombatEvent> hit(CombatEvent.Beam beam, Roach target, ChainLightningSpec spec, double fired) {
        var death = world.killRoach(target.id(), ToolId.CHAIN_STUN_GUN, false).orElseThrow();
        if (beam.bounce() < spec.maxBounces()) {
            pending.add(new Jump(spec, fired, beam.bounce() + 1, target.x(), target.y()));
        }
        return List.of(beam, new CombatEvent.Killed(death));
    }

    void clear() {
        pending.clear();
    }
}
