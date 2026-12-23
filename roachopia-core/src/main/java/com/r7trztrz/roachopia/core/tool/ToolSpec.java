package com.r7trztrz.roachopia.core.tool;

import com.r7trztrz.roachopia.core.entity.DustCanister;

/**
 * Immutable action parameters. Distances use logical pixels and durations use game seconds.
 * All permitted implementations are declared here so the core needs no JSON annotations.
 *
 * @author Simon Tian
 */
public sealed interface ToolSpec {
    /**
     * A strike checks the locked position after the impact delay.
     *
     * @author Simon Tian
     */
    record StrikeSpec(double radius, double cooldownSeconds, double impactDelaySeconds,
                      double splatterProbability, double startleRadius) implements ToolSpec {
        public StrikeSpec {
            positive("radius", radius);
            positive("cooldownSeconds", cooldownSeconds);
            positive("startleRadius", startleRadius);
            if (startleRadius < radius) {
                throw new IllegalArgumentException("startleRadius must cover the strike radius");
            }
            if (!(impactDelaySeconds >= 0 && impactDelaySeconds <= cooldownSeconds)) {
                throw new IllegalArgumentException("impactDelaySeconds must be between zero and cooldownSeconds");
            }
            if (!(splatterProbability >= 0 && splatterProbability <= 1)) {
                throw new IllegalArgumentException("splatterProbability must be between zero and one");
            }
        }
    }

    /**
     * Continuous insecticide coverage while the trigger is held.
     *
     * @author Simon Tian
     */
    record SprayAttackSpec(double radius, double lethalContactSeconds, double retentionSeconds,
                           double recoveryRate) implements ToolSpec {
        public SprayAttackSpec {
            positive("radius", radius);
            positive("lethalContactSeconds", lethalContactSeconds);
            positive("recoveryRate", recoveryRate);
            if (!Double.isFinite(retentionSeconds) || retentionSeconds < 0) {
                throw new IllegalArgumentException("retentionSeconds must be finite and non-negative");
            }
        }
    }

    /**
     * The first laser hit is independent of the subsequent bounce budget.
     *
     * @author Simon Tian
     */
    record ChainLightningSpec(double cooldownSeconds, double chainRadius, int maxBounces,
                              double bounceIntervalSeconds) implements ToolSpec {
        public ChainLightningSpec {
            positive("cooldownSeconds", cooldownSeconds);
            positive("chainRadius", chainRadius);
            positive("maxBounces", maxBounces);
            positive("bounceIntervalSeconds", bounceIntervalSeconds);
        }
    }

    /**
     * Each qualifying stroke applies cleaning power independently to every touched stain.
     *
     * @author Simon Tian
     */
    record WipeSpec(double radius, int power, double minStrokeDistance) implements ToolSpec {
        public WipeSpec {
            positive("radius", radius);
            positive("power", power);
            positive("minStrokeDistance", minStrokeDistance);
        }
    }

    /**
     * One cleaning spray application per click.
     *
     * @author Simon Tian
     */
    record SprayCleanSpec(double radius, int power) implements ToolSpec {
        public SprayCleanSpec {
            positive("radius", radius);
            positive("power", power);
        }
    }

    /**
     * A powered brush applies cleaning power after uninterrupted contact.
     *
     * @author Simon Tian
     */
    record ScrubSpec(double radius, int power, double contactSeconds) implements ToolSpec {
        public ScrubSpec {
            positive("radius", radius);
            positive("power", power);
            positive("contactSeconds", contactSeconds);
        }
    }

    /**
     * A single grab selects up to the given number of corpses at the press position.
     *
     * @author Simon Tian
     */
    record GrabSpec(double radius, int capacity) implements ToolSpec {
        public GrabSpec {
            positive("radius", radius);
            positive("capacity", capacity);
        }
    }

    /**
     * A scoop collects along the swept path until full.
     *
     * @author Simon Tian
     */
    record ScoopSpec(double radius, int capacity) implements ToolSpec {
        public ScoopSpec {
            positive("radius", radius);
            positive("capacity", capacity);
        }
    }

    /**
     * A full vacuum either stops or ejects its entire load into a single canister.
     *
     * @author Simon Tian
     */
    record VacuumSpec(double radius, int capacity, double intakeIntervalSeconds,
                      boolean autoEject) implements ToolSpec {
        public VacuumSpec {
            positive("radius", radius);
            positive("capacity", capacity);
            positive("intakeIntervalSeconds", intakeIntervalSeconds);
            if (autoEject && capacity > DustCanister.CAPACITY) {
                throw new IllegalArgumentException("An ejected load must fit in one dust canister");
            }
        }
    }

    private static void positive(String name, double value) {
        if (!Double.isFinite(value) || value <= 0) {
            throw new IllegalArgumentException(name + " must be finite and positive");
        }
    }
}
