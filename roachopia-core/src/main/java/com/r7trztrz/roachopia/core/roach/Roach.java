package com.r7trztrz.roachopia.core.roach;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile;
import com.r7trztrz.roachopia.core.behavior.DirectionSelector;
import com.r7trztrz.roachopia.core.behavior.MouseProximity;
import com.r7trztrz.roachopia.core.behavior.RoachBehavior;
import com.r7trztrz.roachopia.core.entity.WorldEntity;
import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;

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
public final class Roach implements WorldEntity {
    private static final int MAX_CONTACTS_PER_UPDATE = 64;
    private static final int MAX_DECISIONS_PER_UPDATE = 1024;

    private final UUID id;
    private final SpawnOrigin origin;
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
    private double turnStart;
    private double turnAngle;
    private RoachState afterBrake;
    private RoachState afterTurn;
    private double escapeHeading;
    private double startleCooldown;
    private double flightDuration;
    private boolean escapeFlight;
    private RoachBehavior behavior;
    private RandomGenerator movementRandom;

    /** Creates an ordinary roach at the start of its entry into the world. */
    public static Roach entering(double x, double y, double heading) {
        return entering(x, y, heading, SpawnOrigin.MANUAL);
    }

    public static Roach entering(double x, double y, double heading, SpawnOrigin origin) {
        return new Roach(UUID.randomUUID(), RoachAttributes.DEFAULT, RoachAppearance.DEFAULT,
                x, y, heading, RoachState.ENTERING, origin);
    }

    /** Accepts explicit identity and traits so creation does not depend on a renderer or random placement. */
    public Roach(UUID id, RoachAttributes attributes, RoachAppearance appearance,
                 double x, double y, double heading, RoachState state) {
        this(id, attributes, appearance, x, y, heading, state, SpawnOrigin.UNKNOWN);
    }

    public Roach(UUID id, RoachAttributes attributes, RoachAppearance appearance,
                 double x, double y, double heading, RoachState state, SpawnOrigin origin) {
        this.origin = Objects.requireNonNull(origin, "origin");
        this.id = Objects.requireNonNull(id, "id");
        this.attributes = Objects.requireNonNull(attributes, "attributes");
        this.appearance = Objects.requireNonNull(appearance, "appearance");
        if (state == RoachState.FLYING) {
            throw new IllegalArgumentException("Flight requires a takeoff decision");
        }
        if (state == RoachState.STARTLED || state == RoachState.ESCAPING) {
            throw new IllegalArgumentException("A threat response requires a mouse encounter");
        }
        if (state == RoachState.BRAKING) {
            throw new IllegalArgumentException("Braking requires a preceding run");
        }
        if (state == RoachState.TURNING) {
            throw new IllegalArgumentException("A turn must begin with a target heading");
        }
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

    @Override
    public UUID id() {
        return id;
    }

    public SpawnOrigin origin() {
        return origin;
    }

    public RoachAttributes attributes() {
        return attributes;
    }

    public RoachAppearance appearance() {
        return appearance;
    }

    @Override
    public double x() {
        return x;
    }

    @Override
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
        if (usesDecisionTimer()) {
            behavior.schedule(state);
        }
    }

    public MouseProximity mouseProximity() {
        return behavior == null ? MouseProximity.OUTSIDE : behavior.mouseProximity();
    }

    /** Keep sensing independent of the current movement or animation state. */
    public void observeMouse(double mouseX, double mouseY) {
        if (behavior != null) {
            behavior.observeMouse(mouseX - x, mouseY - y);
            if (canStartle() && behavior.shouldStartle()) {
                beginStartle(mouseX, mouseY);
            }
        }
    }

    /** An impact bypasses the mouse probability roll but respects escape immunity and cooldown. */
    public void startleFromImpact(double impactX, double impactY) {
        if (!Double.isFinite(impactX) || !Double.isFinite(impactY)) {
            throw new IllegalArgumentException("Impact coordinates must be finite");
        }
        if (behavior != null && canStartle()) {
            beginStartle(impactX, impactY);
        }
    }

    private void beginStartle(double threatX, double threatY) {
        escapeHeading = behavior.escapeHeading(x - threatX, y - threatY);
        changeState(RoachState.STARTLED);
    }

    private boolean canStartle() {
        return startleCooldown <= 1e-12 && switch (state) {
            case WALKING, RUNNING, IDLE -> true;
            case TURNING -> afterTurn != RoachState.ESCAPING;
            default -> false;
        };
    }

    public double startleDuration() {
        return state == RoachState.STARTLED ? behavior.perception().startleDuration() : 0;
    }

    private double advanceStartle(double seconds) {
        double duration = startleDuration();
        double slice = Math.min(seconds, duration - stateTime);
        advanceTime(slice);
        if (duration - stateTime <= 1e-12) {
            double delta = DirectionSelector.shortestDelta(heading, escapeHeading);
            if (Math.abs(delta) < 1e-9) {
                beginEscape();
            } else {
                beginTurn(delta, RoachState.ESCAPING);
            }
        }
        return slice;
    }

    /** Decide after the turn so a cooldown can expire during the reaction. */
    private void beginEscape() {
        if (behavior.chooseEscapeFlight()) {
            beginFlight(true);
        } else {
            changeState(RoachState.ESCAPING);
        }
    }

    private void beginFlight(boolean escaping) {
        escapeFlight = escaping;
        flightDuration = behavior.chooseFlightDuration();
        changeState(RoachState.FLYING);
    }

    /** Planned airborne time, shortened when an edge is closer than the destination. */
    public double flightDuration() {
        return state == RoachState.FLYING ? flightDuration : 0;
    }

    private double advanceFlight(double seconds, double radius, double maxX, double maxY) {
        double speed = behavior.flightSpeed();
        double wall = distanceToWall(radius, maxX, maxY);
        // Recheck on resize. Fold the wings before contact, without a ground brake.
        double untilWall = wall / speed;
        boolean edge = untilWall <= flightDuration - stateTime + 1e-12;
        if (edge) {
            flightDuration = stateTime + untilWall;
        }
        double slice = Math.min(seconds, flightDuration - stateTime);
        boolean landing = flightDuration - stateTime - slice <= 1e-12;
        move(edge && landing ? wall : speed * slice);
        clampPosition(radius, maxX, maxY);
        advanceTime(slice);
        if (landing) {
            if (edge) {
                turnInward(radius, maxX, maxY);
            } else {
                changeState(RoachState.WALKING);
            }
        }
        return slice;
    }

    public void clearMouse() {
        if (behavior != null) {
            behavior.clearMouse();
        }
    }

    private boolean usesDecisionTimer() {
        return state == RoachState.IDLE || isMoving();
    }

    public void startWalking() {
        if (state == RoachState.IDLE) {
            changeState(RoachState.WALKING);
        }
    }

    private boolean isMoving() {
        return state == RoachState.WALKING || isRunning();
    }

    private boolean isRunning() {
        return state == RoachState.RUNNING || state == RoachState.ESCAPING;
    }

    private double movementSpeed() {
        return isRunning() ? attributes.runSpeed() : attributes.walkSpeed();
    }

    public void stopWalking() {
        if (state == RoachState.FLYING) {
            changeState(RoachState.IDLE);
        } else if (isRunning() && behavior != null) {
            beginBrake(RoachState.IDLE);
        } else if (isMoving()) {
            changeState(RoachState.IDLE);
        }
    }

    /** Consume only elapsed simulation time, including partial frames after escape. */
    private void advanceTime(double seconds) {
        stateTime += seconds;
        behavior.advanceCooldown(seconds);
        startleCooldown = Math.max(0, startleCooldown - seconds);
    }

    private void changeState(RoachState next) {
        if (state == RoachState.FLYING) {
            behavior.landed();
        }
        if (state == RoachState.ESCAPING || (state == RoachState.FLYING && escapeFlight)) {
            startleCooldown = behavior.perception().startleCooldown();
        }
        state = next;
        stateTime = 0;
        if (behavior != null && usesDecisionTimer()) {
            behavior.schedule(next);
        }
    }

    /** Duration of the current brake in simulation seconds, or zero outside braking. */
    public double brakeDuration() {
        return state == RoachState.BRAKING ? behavior.brakeDuration() : 0;
    }

    private void beginBrake(RoachState destination) {
        afterBrake = destination;
        changeState(RoachState.BRAKING);
    }

    private double advanceBrake(double seconds, double radius, double maxX, double maxY) {
        double duration = brakeDuration();
        double slice = Math.min(seconds, duration - stateTime);
        advanceTime(slice);
        if (duration - stateTime <= 1e-12) {
            // Resolve the heading against the latest bounds in case the world resized.
            if (afterBrake == RoachState.TURNING) {
                turnInward(radius, maxX, maxY);
            } else {
                changeState(afterBrake);
            }
        }
        return slice;
    }

    private void turnInward(double radius, double maxX, double maxY) {
        double target = DirectionSelector.inwardHeading(x, y, radius, maxX, maxY, movementRandom);
        double delta = DirectionSelector.shortestDelta(heading, target);
        if (delta == 0) {
            changeState(RoachState.WALKING);
        } else {
            beginTurn(delta, RoachState.WALKING);
        }
    }

    /** Signed total turn in degrees, used to synchronize local stepping with rotation. */
    public double turnAngle() {
        return state == RoachState.TURNING ? turnAngle : 0;
    }

    private void beginTurn(double delta, RoachState destination) {
        afterTurn = destination;
        turnStart = heading;
        turnAngle = delta;
        changeState(RoachState.TURNING);
    }

    private double advanceTurn(double seconds) {
        double duration = Math.abs(turnAngle) / attributes.turnSpeed();
        double slice = Math.min(seconds, duration - stateTime);
        advanceTime(slice);
        if (duration - stateTime <= 1e-12) {
            turnTo(turnStart + turnAngle);
            if (afterTurn == RoachState.ESCAPING) {
                beginEscape();
            } else {
                changeState(afterTurn);
            }
        } else {
            turnTo(turnStart + turnAngle * (stateTime / duration));
        }
        return slice;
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
        double speed = movementSpeed();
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
            if (isMoving()) {
                walkInside(remaining, radius, maxX, maxY, random);
            }
            return;
        }

        // Split at decision boundaries so a partial frame belongs to the new state.
        // Bound work for pathological sub-nanosecond durations or huge time steps.
        for (int i = 0; deltaSeconds > 0 && i < MAX_DECISIONS_PER_UPDATE; i++) {
            if (state == RoachState.FLYING) {
                deltaSeconds -= advanceFlight(deltaSeconds, radius, maxX, maxY);
                continue;
            }
            if (state == RoachState.STARTLED) {
                deltaSeconds -= advanceStartle(deltaSeconds);
                continue;
            }
            if (state == RoachState.BRAKING) {
                deltaSeconds -= advanceBrake(deltaSeconds, radius, maxX, maxY);
                continue;
            }
            if (state == RoachState.TURNING) {
                deltaSeconds -= advanceTurn(deltaSeconds);
                continue;
            }
            double slice = Math.min(deltaSeconds, behavior.remainingSeconds());
            if (isMoving() && (maxX > radius || maxY > radius)) {
                // A decision can switch gait partway through a single update.
                speed = movementSpeed();
                // Contact takes priority over an autonomous decision at the same instant.
                double wall = distanceToWall(radius, maxX, maxY);
                if (wall <= speed * slice) {
                    move(wall);
                    clampPosition(radius, maxX, maxY);
                    advanceTime(wall / speed);
                    deltaSeconds = Math.max(0, deltaSeconds - wall / speed);
                    if (isRunning()) {
                        beginBrake(RoachState.TURNING);
                    } else {
                        turnInward(radius, maxX, maxY);
                    }
                    continue;
                }
                move(speed * slice);
                clampPosition(radius, maxX, maxY);
            }
            advanceTime(slice);
            deltaSeconds -= slice;
            RoachState next = behavior.advance(state, slice);
            if (next == RoachState.FLYING) {
                beginFlight(false);
            } else if (next == RoachState.TURNING) {
                beginTurn(behavior.chooseTurn(), RoachState.WALKING);
            } else if (next != state) {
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
            double wall = distanceToWall(radius, maxX, maxY);
            double step = Math.min(remaining, wall);
            move(step);
            clampPosition(radius, maxX, maxY);
            remaining -= step;
            if (step == wall) {
                turnTo(DirectionSelector.inwardHeading(x, y, radius, maxX, maxY, random));
            }
        }
    }

    private double distanceToWall(double radius, double maxX, double maxY) {
        return Math.min(wallDistance(x, directionX, radius, maxX),
                wallDistance(y, directionY, radius, maxY));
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
