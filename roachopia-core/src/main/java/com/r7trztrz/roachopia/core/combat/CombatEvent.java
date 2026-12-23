package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.world.DeathResult;

/**
 * Immutable outcomes for presentation and statistics, without references to live roaches.
 *
 * @author Simon Tian
 */
public sealed interface CombatEvent {
    double timeSeconds();

    /**
     * Every strike lands, including misses. The action retains the locked target and tool.
     *
     * @author Simon Tian
     */
    record Impact(ToolController.Action action, double timeSeconds) implements CombatEvent {
    }

    /**
     * A successful world transition with the exact corpse and optional stain.
     *
     * @author Simon Tian
     */
    record Killed(DeathResult result) implements CombatEvent {
        @Override
        public double timeSeconds() {
            return result.corpse().deathTimeSeconds();
        }
    }
}
