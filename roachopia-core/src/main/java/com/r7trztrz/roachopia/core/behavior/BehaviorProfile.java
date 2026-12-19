package com.r7trztrz.roachopia.core.behavior;

import java.util.List;
import java.util.Objects;

/**
 * Immutable behavior settings shared by ordinary residents. Durations use seconds,
 * distances use logical pixels, and angles use degrees. Appearance is independent.
 *
 * @author Simon Tian
 */
public record BehaviorProfile(int schemaVersion, DurationRange idle, DurationRange walk,
                              DurationRange run, double brakeDuration, Flight flight,
                              Perception perception, List<TurnBand> turns,
                              Decisions walkDecisions, Decisions idleDecisions) {
    public BehaviorProfile {
        if (schemaVersion != 1) {
            throw new IllegalArgumentException("Unsupported behavior version: " + schemaVersion);
        }
        Objects.requireNonNull(idle, "idle");
        Objects.requireNonNull(walk, "walk");
        Objects.requireNonNull(run, "run");
        Objects.requireNonNull(flight, "flight");
        Objects.requireNonNull(perception, "perception");
        Objects.requireNonNull(walkDecisions, "walkDecisions");
        Objects.requireNonNull(idleDecisions, "idleDecisions");
        positive("brakeDuration", brakeDuration);
        turns = List.copyOf(turns);
        if (turns.stream().noneMatch(band -> band.weight() > 0)) {
            throw new IllegalArgumentException("Expected at least one selectable turn band");
        }
    }

    /**
     * A fixed duration is represented by equal endpoints.
     *
     * @author Simon Tian
     */
    public record DurationRange(double minDuration, double maxDuration) {
        public DurationRange {
            positive("minDuration", minDuration);
            positive("maxDuration", maxDuration);
            if (maxDuration < minDuration) {
                throw new IllegalArgumentException("maxDuration must be at least minDuration");
            }
        }
    }

    /**
     * Both voluntary and escape flights share the ability gate and cooldown.
     *
     * @author Simon Tian
     */
    public record Flight(boolean enabled, double speed, DurationRange duration, double cooldown) {
        public Flight {
            positive("flight.speed", speed);
            Objects.requireNonNull(duration, "flight.duration");
            nonNegative("flight.cooldown", cooldown);
        }
    }

    /**
     * The larger reset radius prevents repeated triggers near the detection boundary.
     *
     * @author Simon Tian
     */
    public record Perception(double detectionRadius, double resetRadius, double startleProbability,
                             double startleDuration, double startleCooldown, DurationRange escapeDuration,
                             double escapeDeviation, double escapeFlightProbability) {
        public Perception {
            positive("detectionRadius", detectionRadius);
            positive("resetRadius", resetRadius);
            if (resetRadius <= detectionRadius) {
                throw new IllegalArgumentException("resetRadius must exceed detectionRadius");
            }
            probability("startleProbability", startleProbability);
            positive("startleDuration", startleDuration);
            nonNegative("startleCooldown", startleCooldown);
            Objects.requireNonNull(escapeDuration, "escapeDuration");
            nonNegative("escapeDeviation", escapeDeviation);
            if (escapeDeviation > 90) {
                throw new IllegalArgumentException("escapeDeviation must not point towards the threat");
            }
            probability("escapeFlightProbability", escapeFlightProbability);
        }
    }

    /**
     * Unsigned turn magnitude. The direction is chosen separately.
     *
     * @author Simon Tian
     */
    public record TurnBand(double minDegrees, double maxDegrees, int weight) {
        public TurnBand {
            positive("minDegrees", minDegrees);
            positive("maxDegrees", maxDegrees);
            if (maxDegrees < minDegrees || maxDegrees > 180 || weight < 0) {
                throw new IllegalArgumentException("Invalid turn range or weight");
            }
        }
    }

    /**
     * Relative weights need not sum to 100. Ground choices remain available
     * while flight is disabled or cooling down.
     *
     * @author Simon Tian
     */
    public record Decisions(int walk, int turn, int idle, int run, int fly) {
        public Decisions {
            if (walk < 0 || turn < 0 || idle < 0 || run < 0 || fly < 0) {
                throw new IllegalArgumentException("Decision weights must be non-negative");
            }
            if (walk == 0 && turn == 0 && idle == 0 && run == 0) {
                throw new IllegalArgumentException("Expected at least one ground decision");
            }
        }
    }

    private static void positive(String name, double value) {
        if (!Double.isFinite(value) || value <= 0) {
            throw new IllegalArgumentException(name + " must be finite and positive");
        }
    }

    private static void nonNegative(String name, double value) {
        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException(name + " must be finite and non-negative");
        }
    }

    private static void probability(String name, double value) {
        nonNegative(name, value);
        if (value > 1) {
            throw new IllegalArgumentException(name + " must not exceed one");
        }
    }
}
