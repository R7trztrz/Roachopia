package com.r7trztrz.roachopia.core.behavior;

import com.r7trztrz.roachopia.core.roach.RoachState;

import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Schedules one resident's decisions independently of the rendering cadence.
 * The owning roach retains its state and animation clocks across repeated choices.
 *
 * @author Simon Tian
 */
public final class RoachBehavior {
    private final BehaviorProfile profile;
    private final RandomGenerator random;
    private double remaining;
    private double flightCooldown;
    private MouseProximity mouseProximity = MouseProximity.OUTSIDE;

    public MouseProximity mouseProximity() {
        return mouseProximity;
    }

    public void clearMouse() {
        mouseProximity = MouseProximity.OUTSIDE;
    }

    /** Separate entry and release thresholds prevent repeated rolls at the boundary. */
    public void observeMouse(double dx, double dy) {
        var perception = profile.perception();
        double distanceSquared = dx * dx + dy * dy;
        if (mouseProximity == MouseProximity.OUTSIDE) {
            double radius = perception.detectionRadius();
            if (distanceSquared <= radius * radius) {
                mouseProximity = MouseProximity.ENTERED;
            }
        } else {
            double radius = perception.resetRadius();
            mouseProximity = distanceSquared >= radius * radius
                    ? MouseProximity.OUTSIDE : MouseProximity.NEAR;
        }
    }

    public RoachBehavior(BehaviorProfile profile, RandomGenerator random) {
        this.profile = Objects.requireNonNull(profile, "profile");
        this.random = Objects.requireNonNull(random, "random");
    }

    /** Start a new interval after entry, an external state change or a decision. */
    public void schedule(RoachState state) {
        var range = switch (state) {
            case WALKING -> profile.walk();
            case RUNNING -> profile.run();
            case ESCAPING -> perception().escapeDuration();
            case IDLE -> profile.idle();
            case ENTERING, TURNING, BRAKING, STARTLED, FLYING ->
                    throw new IllegalArgumentException("No decision interval for " + state);
        };
        remaining = duration(range);
    }

    private double duration(BehaviorProfile.DurationRange range) {
        return range.minDuration() == range.maxDuration() ? range.minDuration()
                : random.nextDouble(range.minDuration(), range.maxDuration());
    }

    public double flightSpeed() {
        return profile.flight().speed();
    }

    public double chooseFlightDuration() {
        return duration(profile.flight().duration());
    }

    private boolean canFly() {
        return profile.flight().enabled() && flightCooldown <= 1e-12;
    }

    public boolean chooseEscapeFlight() {
        return canFly() && random.nextDouble() < perception().escapeFlightProbability();
    }

    public void landed() {
        flightCooldown = profile.flight().cooldown();
    }

    /** Count simulation time in all phases, including braking and turning. */
    public void advanceCooldown(double seconds) {
        flightCooldown = Math.max(0, flightCooldown - seconds);
    }

    public BehaviorProfile.Perception perception() {
        return profile.perception();
    }

    /** Sample once on entry, even when the encounter lasts many frames. */
    public boolean shouldStartle() {
        return mouseProximity == MouseProximity.ENTERED
                && random.nextDouble() < perception().startleProbability();
    }

    /** Choose the direction at detection time, before the mouse can move away. */
    public double escapeHeading(double awayX, double awayY) {
        if (awayX == 0 && awayY == 0) {
            return random.nextDouble(360);
        }
        double spread = perception().escapeDeviation();
        double offset = spread == 0 ? 0 : random.nextDouble(-spread, spread);
        return Math.toDegrees(Math.atan2(awayY, awayX)) + offset;
    }

    public double brakeDuration() {
        return profile.brakeDuration();
    }

    public double chooseTurn() {
        return DirectionSelector.randomTurn(profile.turns(), random);
    }

    public double remainingSeconds() {
        return remaining;
    }

    /** Consume at most one interval. The caller advances motion for the same slice. */
    public RoachState advance(RoachState state, double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0 || seconds > remaining) {
            throw new IllegalArgumentException("Invalid decision time slice");
        }
        if (seconds == 0) {
            return state;
        }
        remaining -= seconds;
        // Absorb floating point residue at exact 30/60 Hz boundaries.
        if (remaining > 1e-12) {
            return state;
        }
        if (state == RoachState.RUNNING || state == RoachState.ESCAPING) {
            return RoachState.WALKING;
        }
        var weights = switch (state) {
            case WALKING -> profile.walkDecisions();
            case IDLE -> profile.idleDecisions();
            default -> throw new IllegalArgumentException("Unexpected decision state: " + state);
        };
        // Remove unavailable flights without changing the relative ground weights.
        long ground = (long) weights.idle() + weights.walk() + weights.turn() + weights.run();
        long ticket = random.nextLong(ground + (canFly() ? weights.fly() : 0));
        RoachState next;
        if (ticket >= ground) {
            next = RoachState.FLYING;
        } else if (ticket < weights.idle()) {
            next = RoachState.IDLE;
        } else if (ticket < (long) weights.idle() + weights.turn()) {
            next = RoachState.TURNING;
        } else if (ticket < (long) weights.idle() + weights.turn() + weights.run()) {
            next = RoachState.RUNNING;
        } else {
            next = RoachState.WALKING;
        }
        if (next == state) {
            schedule(state);
        }
        return next;
    }
}
