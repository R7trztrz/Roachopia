package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks insecticide exposure on the simulation clock without changing living behavior.
 * Samples include both ends of each time slice so fast sweeps only count actual contact.
 *
 * @author Simon Tian
 */
final class InsecticideSystem {
    private final GameWorld world;
    private final Map<UUID, Exposure> exposures = new HashMap<>();
    private ToolSpec.SprayAttackSpec spray;
    private double startTime;

    /**
     * Relative position at slice start and accumulated contact at the last exit.
     * Recovery is evaluated lazily, including gaps between trigger presses.
     *
     * @author Simon Tian
     */
    private static final class Exposure {
        double x;
        double y;
        double dose;
        double lastContact;
        double expires;
        double sampledAt;
    }

    InsecticideSystem(GameWorld world) {
        this.world = world;
    }

    /** Stop at the earliest lethal dose if current coverage continues. Recheck actual contact after movement. */
    double beginSlice(ToolController tools, double aimX, double aimY, double limit) {
        var tool = tools.activeContinuousTool().orElse(null);
        spray = null;
        if (tool == null || !(tool.spec() instanceof ToolSpec.SprayAttackSpec spec)) {
            return limit;
        }
        spray = spec;
        startTime = world.gameTimeSeconds();
        for (var roach : world.roaches()) {
            var state = exposures.computeIfAbsent(roach.id(), ignored -> new Exposure());
            state.sampledAt = startTime;
            state.x = roach.x() - aimX;
            state.y = roach.y() - aimY;
            if (Math.hypot(state.x, state.y) <= spec.radius()) {
                double needed = spec.lethalContactSeconds() - retainedDose(state, startTime, spec);
                limit = Math.min(limit, needed);
            }
        }
        return limit;
    }

    List<CombatEvent> endSlice(double aimX, double aimY) {
        double now = world.gameTimeSeconds();
        var spec = spray;
        spray = null;
        if (spec == null || now <= startTime) {
            if (!exposures.isEmpty()) {
                exposures.values().removeIf(state -> state.expires <= now);
            }
            return List.of();
        }

        var deaths = new ArrayList<CombatEvent>();
        double dt = now - startTime;
        var residents = world.roaches();
        // Killing removes the current entry from the live view.
        for (int i = 0; i < residents.size();) {
            var roach = residents.get(i);
            var state = exposures.get(roach.id());
            if (state != null && exposed(state, roach.x() - aimX, roach.y() - aimY, dt, spec)) {
                var result = world.killRoach(roach.id(), ToolId.INSECTICIDE, false).orElseThrow();
                deaths.add(new CombatEvent.Killed(result));
                exposures.remove(roach.id());
            } else {
                i++;
            }
        }
        exposures.values().removeIf(state -> state.sampledAt != startTime);
        return List.copyOf(deaths);
    }

    private boolean exposed(Exposure state, double x, double y, double dt, ToolSpec.SprayAttackSpec spec) {
        double dx = x - state.x;
        double dy = y - state.y;
        double length = Math.hypot(dx, dy);
        double radius = spec.radius();
        double enter = 0;
        double exit = 1;
        if (length == 0) {
            if (Math.hypot(x, y) > radius) {
                return false;
            }
        } else {
            // Clip the chord of the spray disk to this slice's relative motion segment.
            double across = (state.x * dy - state.y * dx) / length;
            if (Math.abs(across) >= radius) {
                return false;
            }
            double along = -(state.x * dx + state.y * dy) / length;
            double half = Math.sqrt(radius * radius - across * across);
            enter = Math.max(0, (along - half) / length);
            exit = Math.min(1, (along + half) / length);
            if (exit <= enter) {
                return false;
            }
        }

        state.dose = retainedDose(state, startTime + enter * dt, spec) + (exit - enter) * dt;
        state.lastContact = startTime + exit * dt;
        state.expires = state.lastContact + spec.retentionSeconds() + state.dose / spec.recoveryRate();
        return state.dose + 1e-9 >= spec.lethalContactSeconds();
    }

    private static double retainedDose(Exposure state, double at, ToolSpec.SprayAttackSpec spec) {
        double cooling = Math.max(0, at - state.lastContact - spec.retentionSeconds());
        return Math.max(0, state.dose - cooling * spec.recoveryRate());
    }

    void clear() {
        exposures.clear();
        spray = null;
    }
}
