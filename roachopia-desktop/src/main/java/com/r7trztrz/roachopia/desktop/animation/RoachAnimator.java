package com.r7trztrz.roachopia.desktop.animation;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachState;

import java.util.Objects;
import java.util.UUID;

/**
 * Samples poses from simulation data without mutating entities or reading wall time.
 * A single animator can serve every individual using the same profile.
 *
 * @author Simon Tian
 */
public final class RoachAnimator {
    private static final double TAU = 2 * Math.PI;
    private final AnimationProfile profile;

    public RoachAnimator(AnimationProfile profile) {
        this.profile = Objects.requireNonNull(profile, "profile");
    }

    /** Map simulation states to the visual actions shared with the preview. */
    public static AnimationClip clipFor(RoachState state) {
        return switch (state) {
            case IDLE -> AnimationClip.IDLE;
            case ENTERING, WALKING -> AnimationClip.WALK;
        };
    }

    public RoachPose sample(Roach roach) {
        AnimationClip clip = clipFor(roach.state());
        double progress = switch (clip) {
            case IDLE -> fraction(roach.stateTime(), profile.idle().period());
            // Entry and walking share a continuous stride even when stateTime resets.
            case WALK -> fraction(roach.distanceTraveled(),
                    profile.walk().cycleDistance() * roach.attributes().sizeScale());
        };
        return sampleCycle(clip, progress + phaseOffset(roach.id()));
    }

    /** Sample a cycle directly for scrubbing. One full turn is 1.0, without a UUID offset. */
    public RoachPose sampleCycle(AnimationClip clip, double cycles) {
        if (!Double.isFinite(cycles)) {
            throw new IllegalArgumentException("Cycle position must be finite");
        }
        double phase = TAU * (cycles - Math.floor(cycles));
        double sine = Math.sin(phase);
        double second = Math.cos(2 * phase + 0.4);
        return switch (clip) {
            case IDLE -> {
                var idle = profile.idle();
                yield new RoachPose(1 + idle.breathing() * sine, 0, 0,
                        idle.headRotation() * sine, idle.antennaAmplitude() * Math.sin(phase - 0.3),
                        idle.antennaAmplitude() * second, 0, 0);
            }
            case WALK -> {
                var walk = profile.walk();
                yield new RoachPose(1, walk.bodySway() * sine, walk.bodySway() * Math.sin(2 * phase),
                        walk.headRotation() * sine, walk.antennaAmplitude() * Math.sin(phase - 0.8),
                        walk.antennaAmplitude() * second, walk.stride() * Math.cos(phase), walk.lift() * sine);
            }
        };
    }

    private static double fraction(double value, double period) {
        return (value % period) / period;
    }

    /** Spread UUID hashes across one cycle without consuming gameplay randomness. */
    static double phaseOffset(UUID id) {
        int mixed = id.hashCode() * 0x9E3779B9;
        return Integer.toUnsignedLong(mixed) / 0x1.0p32;
    }
}
