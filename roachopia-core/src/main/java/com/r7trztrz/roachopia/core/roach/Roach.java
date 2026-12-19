package com.r7trztrz.roachopia.core.roach;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile;
import com.r7trztrz.roachopia.core.behavior.RoachBehavior;

import java.util.Objects;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * A single roach with a stable identity and a position in game-world coordinates.
 * The heading is measured clockwise in degrees from the positive X axis.
 *
 * @author Simon Tian
 */
public final class Roach {
    private static final int MAX_CONTACTS_PER_UPDATE = 64;
    private static final int MAX_DECISIONS_PER_UPDATE = 1024;

    private final UUID id;
    private final RoachAttributes attributes;
    private final RoachAppearance appearance;
    private double x;
    private double y;
    private double heading;
    private RoachState state;
    private double stateTime;
    private double distanceTraveled;
    private double directionX;
    private double directionY;
    private RoachBehavior behavior;
    private RandomGenerator movementRandom;

    /** Creates an ordinary roach at the start of its entry into the world. */
    public static Roach entering(double x, double y, double heading) {
        return new Roach(UUID.randomUUID(), RoachAttributes.DEFAULT, RoachAppearance.DEFAULT,
                x, y, heading, RoachState.ENTERING);
    }

    /** Accepts explicit identity and traits so creation does not depend on a renderer or random placement. */
    public Roach(UUID id, RoachAttributes attributes, RoachAppearance appearance,
                 double x, double y, double heading, RoachState state) {
        this.id = Objects.requireNonNull(id, "id");
        this.attributes = Objects.requireNonNull(attributes, "attributes");
        this.appearance = Objects.requireNonNull(appearance, "appearance");
        this.state = Objects.requireNonNull(state, "state");
        reposition(x, y, heading);
    }

    /** Apply a layout change without counting it as movement or restarting the current state. */
    public void reposition(double x, double y, double heading) {
        // An entering roach may start outside the visible world, including at negative coordinates.
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(heading)) {
            throw new IllegalArgumentException("Position and heading must be finite");
        }
        this.x = x;
        this.y = y;
        turnTo(heading);
    }

    private void turnTo(double heading) {
        double degrees = heading % 360;
        if (degrees < 0) {
            degrees += 360;
        }
        // Normalize negative zero and rounding at the upper boundary.
        this.heading = degrees == 0 || degrees == 360 ? 0 : degrees;

        // Exact cardinal components prevent drift along a wall or a one-axis corridor.
        double radians = Math.toRadians(this.heading);
        directionX = this.heading == 90 || this.heading == 270 ? 0 : Math.cos(radians);
        directionY = this.heading == 0 || this.heading == 180 ? 0 : Math.sin(radians);
    }

    public UUID id() {
        return id;
    }

    public RoachAttributes attributes() {
        return attributes;
    }

    public RoachAppearance appearance() {
        return appearance;
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double heading() {
        return heading;
    }

    public RoachState state() {
        return state;
    }

    /** Seconds since the last state change. */
    public double stateTime() {
        return stateTime;
    }

    /** Total path length in logical pixels, including entry and excluding layout changes. */
    public double distanceTraveled() {
        return distanceTraveled;
    }

    /** Separate movement and decision randomness so wall contacts never reschedule behavior. */
    public void enableBehavior(BehaviorProfile profile, long seed) {
        var source = new SplittableRandom(seed);
        behavior = new RoachBehavior(profile, source.split());
        movementRandom = source;
        if (state != RoachState.ENTERING) {
            behavior.schedule(state);
        }
    }

    public void startWalking() {
        if (state == RoachState.IDLE) {
            changeState(RoachState.WALKING);
        }
    }

    public void stopWalking() {
        if (state == RoachState.WALKING) {
            changeState(RoachState.IDLE);
        }
    }

    private void changeState(RoachState next) {
        state = next;
        stateTime = 0;
        if (behavior != null) {
            behavior.schedule(next);
        }
    }

    /** Advance one simulation step, splitting it at the entry line and at wall contacts. */
    public void update(double deltaSeconds, double width, double height, double radius, RandomGenerator random) {
        if (!Double.isFinite(deltaSeconds) || deltaSeconds < 0) {
            throw new IllegalArgumentException("Invalid time step");
        }
        Objects.requireNonNull(random, "random");
        if (!Double.isFinite(width) || !Double.isFinite(height) || !(radius > 0)
                || width < 2 * radius || height < 2 * radius) {
            throw new IllegalArgumentException("World must fit the movement circle");
        }
        if (deltaSeconds == 0) {
            return;
        }

        double maxX = width - radius;
        double maxY = height - radius;
        double speed = attributes.walkSpeed();
        double remaining = speed * deltaSeconds;
        if (state == RoachState.ENTERING) {
            double entry = Math.max(entryDistance(x, directionX, radius, maxX),
                    entryDistance(y, directionY, radius, maxY));
            if (remaining < entry) {
                move(remaining);
                stateTime += deltaSeconds;
                return;
            }
            move(entry);
            clampPosition(radius, maxX, maxY);
            changeState(RoachState.WALKING);
            remaining -= entry;
            deltaSeconds = remaining / speed;
        }
        if (behavior == null) {
            stateTime += deltaSeconds;
            if (state == RoachState.WALKING) {
                walkInside(remaining, radius, maxX, maxY, random);
            }
            return;
        }

        // Split at decision boundaries so a partial frame belongs to the new state.
        // Bound work for pathological sub-nanosecond durations or huge time steps.
        for (int i = 0; deltaSeconds > 0 && i < MAX_DECISIONS_PER_UPDATE; i++) {
            double slice = Math.min(deltaSeconds, behavior.remainingSeconds());
            if (state == RoachState.WALKING) {
                walkInside(speed * slice, radius, maxX, maxY, movementRandom);
            }
            stateTime += slice;
            deltaSeconds -= slice;
            RoachState next = behavior.advance(state, slice);
            if (next != state) {
                changeState(next);
            }
        }
    }

    private void walkInside(double remaining, double radius, double maxX, double maxY, RandomGenerator random) {
        if (maxX == radius && maxY == radius) {
            return;
        }

        // Bound work when the available area is only a fraction of a pixel wide.
        for (int contacts = 0; remaining > 0 && contacts < MAX_CONTACTS_PER_UPDATE; contacts++) {
            double wall = Math.min(wallDistance(x, directionX, radius, maxX),
                    wallDistance(y, directionY, radius, maxY));
            double step = Math.min(remaining, wall);
            move(step);
            clampPosition(radius, maxX, maxY);
            remaining -= step;
            if (step == wall) {
                // A target inside the middle half of the world works at corners too.
                double targetX = radius + (maxX - radius) * (0.25 + random.nextDouble() * 0.5);
                double targetY = radius + (maxY - radius) * (0.25 + random.nextDouble() * 0.5);
                turnTo(Math.toDegrees(Math.atan2(targetY - y, targetX - x)));
            }
        }
    }

    private void move(double distance) {
        x += distance * directionX;
        y += distance * directionY;
        distanceTraveled += distance;
    }

    private void clampPosition(double radius, double maxX, double maxY) {
        x = Math.max(radius, Math.min(maxX, x));
        y = Math.max(radius, Math.min(maxY, y));
    }

    private static double entryDistance(double position, double direction, double min, double max) {
        if (position >= min && position <= max) {
            return 0;
        }
        double gap = (position < min ? min : max) - position;
        if (gap * direction <= 0) {
            throw new IllegalStateException("Entry heading points away from the world");
        }
        return gap / direction;
    }

    private static double wallDistance(double position, double direction, double min, double max) {
        if (direction == 0) {
            return Double.POSITIVE_INFINITY;
        }
        return Math.max(0, ((direction > 0 ? max : min) - position) / direction);
    }
}
