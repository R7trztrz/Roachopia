package com.r7trztrz.roachopia.desktop.animation;

import java.util.Objects;

/**
 * Immutable visual parameters shared by the game and the animation preview.
 * Durations are seconds, rotations are degrees and offsets use rig design units.
 *
 * @author Simon Tian
 */
public record AnimationProfile(int schemaVersion, Idle idle, Gait walk, Gait run, double transitionDuration) {
    public AnimationProfile {
        if (schemaVersion != 1) {
            throw new IllegalArgumentException("Unsupported animation version: " + schemaVersion);
        }
        Objects.requireNonNull(idle, "idle");
        Objects.requireNonNull(walk, "walk");
        Objects.requireNonNull(run, "run");
        nonNegative("transitionDuration", transitionDuration);
    }

    /**
     * Breathing is a fractional change from the resting scale of one.
     *
     * @author Simon Tian
     */
    public record Idle(double period, double breathing, double headRotation, double antennaAmplitude) {
        public Idle {
            positive("idle.period", period);
            nonNegative("idle.breathing", breathing);
            if (breathing >= 1) {
                throw new IllegalArgumentException("idle.breathing must be below one");
            }
            nonNegative("idle.headRotation", headRotation);
            nonNegative("idle.antennaAmplitude", antennaAmplitude);
        }
    }

    /**
     * Cycle distance is measured in logical pixels for an individual at unit scale.
     * The reference gait uses bodySway for both rotation and vertical displacement.
     *
     * @author Simon Tian
     */
    public record Gait(double cycleDistance, double stride, double lift, double bodySway,
                       double headRotation, double antennaAmplitude, double antennaSweep) {
        public Gait {
            nonNegative("gait.antennaSweep", antennaSweep);
            positive("gait.cycleDistance", cycleDistance);
            nonNegative("gait.stride", stride);
            nonNegative("gait.lift", lift);
            nonNegative("gait.bodySway", bodySway);
            nonNegative("gait.headRotation", headRotation);
            nonNegative("gait.antennaAmplitude", antennaAmplitude);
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
}
