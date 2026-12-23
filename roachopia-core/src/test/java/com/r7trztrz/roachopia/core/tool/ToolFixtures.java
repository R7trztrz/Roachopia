package com.r7trztrz.roachopia.core.tool;

import com.r7trztrz.roachopia.core.combat.LaserSight;

import java.util.ArrayList;
import java.util.List;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;

/**
 * Sample tool definitions shared by tests across core packages.
 *
 * @author Simon Tian
 */
public final class ToolFixtures {
    public static final LaserSight SIGHT = new LaserSight(105, 42, 98);

    static final List<List<ToolId>> PATHS = List.of(
            List.of(SLIPPER, SWATTER, ELECTRIC_SWATTER, INSECTICIDE, CHAIN_STUN_GUN),
            List.of(TISSUE, SPONGE, BRUSH, CLEANING_SPRAY, ELECTRIC_SCRUBBER),
            List.of(TWEEZERS, TONGS, SCOOP, HAND_VACUUM, POWER_VACUUM));

    static ToolDefinition definition(ToolId id, int level) {
        return new ToolDefinition(id, level, (level - 1) * 100L, specFor(id));
    }

    /** Returns a fresh mutable list for catalog and player progression tests. */
    public static List<ToolDefinition> definitions() {
        List<ToolDefinition> result = new ArrayList<>();
        for (var path : PATHS) {
            for (int i = 0; i < path.size(); i++) {
                result.add(definition(path.get(i), i + 1));
            }
        }
        return result;
    }

    private ToolFixtures() {
    }

    static ToolSpec specFor(ToolId id) {
        return switch (id) {
            case SLIPPER -> new ToolSpec.StrikeSpec(32, .35, .08, 1, 96);
            case SWATTER -> new ToolSpec.StrikeSpec(48, .28, .06, 1, 120);
            case ELECTRIC_SWATTER -> new ToolSpec.StrikeSpec(64, .22, .04, .5, 144);
            case INSECTICIDE -> new ToolSpec.SprayAttackSpec(80, .25, .15, .5);
            case CHAIN_STUN_GUN -> new ToolSpec.ChainLightningSpec(.8, 180, 25, .025);
            case TISSUE -> new ToolSpec.WipeSpec(24, 1, 24);
            case SPONGE -> new ToolSpec.WipeSpec(36, 2, 24);
            case BRUSH -> new ToolSpec.WipeSpec(48, 3, 24);
            case CLEANING_SPRAY -> new ToolSpec.SprayCleanSpec(64, 4);
            case ELECTRIC_SCRUBBER -> new ToolSpec.ScrubSpec(96, 5, .32);
            case TWEEZERS -> new ToolSpec.GrabSpec(16, 1);
            case TONGS -> new ToolSpec.GrabSpec(24, 2);
            case SCOOP -> new ToolSpec.ScoopSpec(40, 5);
            case HAND_VACUUM -> new ToolSpec.VacuumSpec(64, 10, .125, false);
            case POWER_VACUUM -> new ToolSpec.VacuumSpec(96, 20, .07, true);
        };
    }
}
