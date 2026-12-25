package com.r7trztrz.roachopia.core.tool;

import java.util.Objects;

/**
 * Static gameplay and purchase data for one tool. The ID determines its equipment slot.
 *
 * @author Simon Tian
 */
public record ToolDefinition(ToolId id, int level, long price, ToolSpec spec) {
    public ToolDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(spec, "spec");
        if (level < 1) {
            throw new IllegalArgumentException("Tool level must be positive");
        }
        if (price < 0 || (level == 1 && price != 0)) {
            throw new IllegalArgumentException("Tool price must be non-negative and level one must be free");
        }

        // Validate per tool: even within a slot, different actions have incompatible rules.
        boolean compatible = switch (id) {
            case SLIPPER, SWATTER -> spec instanceof ToolSpec.StrikeSpec strike
                    && strike.splatterProbability() == 1.0;
            case ELECTRIC_SWATTER -> spec instanceof ToolSpec.StrikeSpec;
            case INSECTICIDE -> spec instanceof ToolSpec.SprayAttackSpec;
            case CHAIN_STUN_GUN -> spec instanceof ToolSpec.ChainLightningSpec;
            case TISSUE, SPONGE, BRUSH -> spec instanceof ToolSpec.WipeSpec;
            case CLEANING_SPRAY -> spec instanceof ToolSpec.SprayCleanSpec;
            case ELECTRIC_SCRUBBER -> spec instanceof ToolSpec.ScrubSpec;
            case TWEEZERS -> spec instanceof ToolSpec.GrabSpec grab && grab.capacity() == 1;
            case TONGS -> spec instanceof ToolSpec.GrabSpec grab && grab.capacity() <= 2;
            case SCOOP -> spec instanceof ToolSpec.ScoopSpec;
            case HAND_VACUUM -> spec instanceof ToolSpec.VacuumSpec vacuum && !vacuum.autoEject();
            case POWER_VACUUM -> spec instanceof ToolSpec.VacuumSpec vacuum && vacuum.autoEject();
        };
        if (!compatible) {
            throw new IllegalArgumentException("Incompatible action parameters for " + id + ": " + spec);
        }
    }

    public ToolCategory category() {
        return id.category();
    }
}
