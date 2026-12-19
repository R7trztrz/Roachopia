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
            case BRAKING -> AnimationClip.BRAKE;
            case FLYING -> AnimationClip.FLY;
            case STARTLED -> AnimationClip.STARTLE;
            case RUNNING, ESCAPING -> AnimationClip.RUN;
            case TURNING -> AnimationClip.TURN;
            case ENTERING, WALKING -> AnimationClip.WALK;
        };
    }

    public RoachPose sample(Roach roach) {
        AnimationClip clip = clipFor(roach.state());
        double offset = phaseOffset(roach.id());
        return switch (clip) {
            // One-shot reactions are independent of stride and UUID phase.
            case FLY -> sampleFlight(roach.stateTime() / roach.flightDuration(), roach.flightDuration());
            case STARTLE -> sampleStartle(roach.stateTime() / roach.startleDuration());
            case BRAKE -> sampleBrake(roach.stateTime() / roach.brakeDuration());
            case TURN -> sampleTurn(roach.turnAngle(),
                    roach.stateTime() * roach.attributes().turnSpeed() / Math.abs(roach.turnAngle()));
            case IDLE -> sampleCycle(clip, fraction(roach.stateTime(), profile.idle().period()) + offset);
            // Entry and walking share a continuous stride even when stateTime resets.
            case RUN -> sampleCycle(clip, fraction(roach.distanceTraveled(),
                    profile.run().cycleDistance() * roach.attributes().sizeScale()) + offset);
            case WALK -> sampleCycle(clip, fraction(roach.distanceTraveled(),
                    profile.walk().cycleDistance() * roach.attributes().sizeScale()) + offset);
        };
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
            case FLY -> sampleFlight(cycles - Math.floor(cycles), 1);
            case STARTLE -> sampleStartle(cycles - Math.floor(cycles));
            case BRAKE -> sampleBrake(cycles - Math.floor(cycles));
            case TURN -> sampleTurn(90, cycles - Math.floor(cycles));
            case IDLE -> {
                var idle = profile.idle();
                yield new RoachPose(1 + idle.breathing() * sine, 0, 0,
                        idle.headRotation() * sine, idle.antennaAmplitude() * Math.sin(phase - 0.3),
                        idle.antennaAmplitude() * second, 0, 0, 0);
            }
            case WALK, RUN -> {
                var gait = clip == AnimationClip.RUN ? profile.run() : profile.walk();
                yield new RoachPose(1, gait.bodySway() * sine, gait.bodySway() * Math.sin(2 * phase),
                        gait.headRotation() * sine, gait.antennaAmplitude() * Math.sin(phase - 0.8),
                        gait.antennaAmplitude() * second, gait.stride() * Math.cos(phase),
                        gait.lift() * sine, gait.antennaSweep());
            }
        };
    }

    /** Sample a whole takeoff-to-landing arc, with wingbeats driven by elapsed time. */
    public RoachPose sampleFlight(double progress, double duration) {
        if (!Double.isFinite(progress) || !Double.isFinite(duration) || duration <= 0) {
            throw new IllegalArgumentException("Expected finite progress and positive flight duration");
        }
        if (progress <= 0 || progress >= 1) {
            return RoachPose.REST;
        }
        var flight = FlightPose.sample(progress, progress * duration);
        return new RoachPose(1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, flight);
    }

    private static RoachPose sampleStartle(double progress) {
        if (progress <= 0 || progress >= 1) {
            return RoachPose.REST;
        }
        double wave = Math.sin(Math.PI * progress);
        double intensity = wave * wave;
        return new RoachPose(1 - 0.09 * intensity, 0, -39 * intensity, 0, 0, 0, 0, 0, 0,
                1 + 0.15 * intensity, -51 * intensity, intensity, FlightPose.FOLDED);
    }

    private static RoachPose sampleBrake(double progress) {
        if (progress <= 0 || progress >= 1) {
            return RoachPose.REST;
        }
        // The prototype's compression and rebound share a smooth envelope.
        double impulse = Math.sin(9 * progress) * Math.sin(Math.PI * progress);
        return new RoachPose(1 + 0.14 * impulse, 0, 0, 0, 0, 0, 0, 0, 0,
                1 - 0.12 * impulse, 35 * impulse, 0, FlightPose.FOLDED);
    }

    /** Sample local footwork and head lead. The caller rotates the entire rig. */
    public RoachPose sampleTurn(double degrees, double progress) {
        if (!Double.isFinite(degrees) || !Double.isFinite(progress)) {
            throw new IllegalArgumentException("Expected a finite turn angle and progress");
        }
        if (progress <= 0 || progress >= 1) {
            return RoachPose.REST;
        }
        var walk = profile.walk();
        double envelope = Math.sin(Math.PI * progress);
        double lead = Math.signum(degrees) * envelope;
        double phase = TAU * progress * Math.max(1, Math.round(Math.abs(degrees) / 90));
        double step = Math.sin(phase) * envelope;
        return new RoachPose(1, 0, 0, walk.headRotation() * 3 * lead,
                walk.antennaAmplitude() * (lead + 0.4 * step),
                walk.antennaAmplitude() * (lead - 0.4 * step),
                walk.stride() * 0.35 * lead * Math.cos(phase), walk.lift() * 0.75 * step, 0);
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
