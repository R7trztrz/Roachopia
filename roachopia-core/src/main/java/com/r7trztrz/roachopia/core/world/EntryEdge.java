package com.r7trztrz.roachopia.core.world;

import com.r7trztrz.roachopia.core.roach.Roach;

import java.util.random.RandomGenerator;

/**
 * Converts edge-local placement into world coordinates and clockwise headings.
 *
 * @author Simon Tian
 */
enum EntryEdge {
    TOP(90, -1), BOTTOM(270, 1), LEFT(0, 1), RIGHT(180, -1);

    private final double inward;
    private final int tangentSign;

    EntryEdge(double inward, int tangentSign) {
        this.inward = inward;
        this.tangentSign = tangentSign;
    }

    static EntryEdge choose(double width, double height, RandomGenerator random) {
        // Weight the two pairs of edges by length, then choose a side of that pair.
        if (random.nextDouble() < width / (width + height)) {
            return random.nextBoolean() ? TOP : BOTTOM;
        }
        return random.nextBoolean() ? LEFT : RIGHT;
    }

    Roach spawn(double width, double height, double radius, RandomGenerator random) {
        double length = horizontal() ? width : height;
        double along = radius + random.nextDouble() * (length - 2 * radius);
        double min = -maxTilt(along - radius, radius);
        double max = maxTilt(length - radius - along, radius);
        double tilt = min + random.nextDouble() * (max - min);
        double x = horizontal() ? along : this == LEFT ? -radius : width + radius;
        double y = horizontal() ? (this == TOP ? -radius : height + radius) : along;
        return Roach.entering(x, y, inward + tangentSign * tilt);
    }

    static Roach resizeEntry(Roach roach, double radius, double width, double height,
                             double newWidth, double newHeight) {
        if (roach.x() < radius) {
            return LEFT.reposition(roach, radius, height, newHeight, roach.x());
        }
        if (roach.x() > width - radius) {
            return RIGHT.reposition(roach, radius, height, newHeight, newWidth - (width - roach.x()));
        }
        if (roach.y() < radius) {
            return TOP.reposition(roach, radius, width, newWidth, roach.y());
        }
        return BOTTOM.reposition(roach, radius, width, newWidth, newHeight - (height - roach.y()));
    }

    private Roach reposition(Roach roach, double radius, double oldLength, double newLength, double across) {
        double oldAlong = horizontal() ? roach.x() : roach.y();
        double fraction = oldLength == 2 * radius ? 0.5 : (oldAlong - radius) / (oldLength - 2 * radius);
        double along = radius + fraction * (newLength - 2 * radius);
        double angle = (roach.heading() - inward + 540) % 360 - 180;
        double min = -maxTilt(along - radius, radius);
        double max = maxTilt(newLength - radius - along, radius);
        double tilt = Math.max(min, Math.min(max, angle * tangentSign));
        return new Roach(roach.id(), roach.attributes(), roach.appearance(),
                horizontal() ? along : across, horizontal() ? across : along,
                inward + tangentSign * tilt, roach.state());
    }

    private boolean horizontal() {
        return this == TOP || this == BOTTOM;
    }

    // The center travels one diameter inward before the circle fully clears the edge.
    // Bound its sideways travel so it cannot intersect an adjacent edge on the way.
    private static double maxTilt(double clearance, double radius) {
        return Math.min(45, Math.toDegrees(Math.atan2(clearance, 2 * radius)));
    }
}
