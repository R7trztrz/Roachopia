package com.r7trztrz.roachopia.core.roach;

import java.util.Objects;
import java.util.UUID;

/**
 * A single roach with a stable identity and a position in game-world coordinates.
 * The heading is measured clockwise in degrees from the positive X axis.
 *
 * @author Simon Tian
 */
public final class Roach {
    private final UUID id;
    private final RoachAttributes attributes;
    private final RoachAppearance appearance;
    private final double x;
    private final double y;
    private final double heading;
    private final RoachState state;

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
        // An entering roach may start outside the visible world, including at negative coordinates.
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(heading)) {
            throw new IllegalArgumentException("Position and heading must be finite");
        }
        this.x = x;
        this.y = y;
        double degrees = heading % 360;
        if (degrees < 0) {
            degrees += 360;
        }
        // Normalize negative zero and rounding at the upper boundary.
        this.heading = degrees == 0 || degrees == 360 ? 0 : degrees;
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
}
