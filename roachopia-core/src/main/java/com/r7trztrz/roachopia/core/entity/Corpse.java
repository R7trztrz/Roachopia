package com.r7trztrz.roachopia.core.entity;

import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.Objects;
import java.util.UUID;

/**
 * An immutable snapshot of a killed roach. The tool resolves the splatter roll once,
 * so the death pose and the world's stain generation use the same outcome.
 *
 * @author Simon Tian
 */
public record Corpse(UUID id, double x, double y, double heading, RoachAppearance appearance,
                     ToolId killingTool, boolean splattered, long saleValue, double deathTimeSeconds, SpawnOrigin origin)
        implements WorldEntity {
    public static final long DEFAULT_SALE_VALUE = 5L;
    public static final double DEATH_DURATION_SECONDS = 0.25;

    /** Existing snapshots without attribution cannot be assigned to a viewer retroactively. */
    public Corpse(UUID id, double x, double y, double heading, RoachAppearance appearance,
                  ToolId killingTool, boolean splattered, long saleValue, double deathTimeSeconds) {
        this(id, x, y, heading, appearance, killingTool, splattered, saleValue, deathTimeSeconds, SpawnOrigin.UNKNOWN);
    }

    public Corpse {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(appearance, "appearance");
        Objects.requireNonNull(killingTool, "killingTool").requireCombat();
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(heading)) {
            throw new IllegalArgumentException("Position and heading must be finite");
        }
        if (saleValue < 0) {
            throw new IllegalArgumentException("Sale value cannot be negative");
        }
        requireGameTime(deathTimeSeconds);
        boolean valid = switch (killingTool) {
            case SLIPPER, SWATTER -> splattered;
            case ELECTRIC_SWATTER -> true;
            case INSECTICIDE, CHAIN_STUN_GUN -> !splattered;
            default -> throw new IllegalArgumentException("Missing splatter rule for " + killingTool);
        };
        if (!valid) {
            throw new IllegalArgumentException("Invalid splatter outcome for " + killingTool);
        }
    }

    /** Captures the current pose without retaining or mutating the living roach. */
    public static Corpse from(Roach roach, ToolId tool, boolean splattered, double deathTimeSeconds) {
        return from(roach, tool, splattered, deathTimeSeconds, DEFAULT_SALE_VALUE);
    }

    public static Corpse from(Roach roach, ToolId tool, boolean splattered, double deathTimeSeconds, long saleValue) {
        Objects.requireNonNull(roach, "roach");
        return new Corpse(roach.id(), roach.x(), roach.y(), roach.heading(), roach.appearance(),
                tool, splattered, saleValue, deathTimeSeconds, roach.origin());
    }

    /** Dropping changes only the ground position of an existing snapshot. */
    public Corpse at(double x, double y) {
        return new Corpse(id, x, y, heading, appearance, killingTool, splattered, saleValue, deathTimeSeconds, origin);
    }

    public DeathCause deathCause() {
        return switch (killingTool) {
            case SLIPPER, SWATTER -> DeathCause.PHYSICAL;
            case INSECTICIDE -> DeathCause.POISON;
            case ELECTRIC_SWATTER, CHAIN_STUN_GUN -> DeathCause.ELECTRIC;
            default -> throw new IllegalStateException("Missing death cause for " + killingTool);
        };
    }

    public CorpseAppearance corpseAppearance() {
        if (splattered) {
            return CorpseAppearance.FLATTENED;
        }
        return deathCause() == DeathCause.ELECTRIC ? CorpseAppearance.CHARRED : CorpseAppearance.NORMAL;
    }

    /** Uses the simulation clock so pausing the game also pauses the death animation. */
    public boolean isCollectible(double gameTimeSeconds) {
        requireGameTime(gameTimeSeconds);
        return gameTimeSeconds >= deathTimeSeconds + DEATH_DURATION_SECONDS;
    }

    private static void requireGameTime(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) {
            throw new IllegalArgumentException("Game time must be finite and non-negative");
        }
    }
}
