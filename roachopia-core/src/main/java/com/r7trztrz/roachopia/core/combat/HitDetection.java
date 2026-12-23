package com.r7trztrz.roachopia.core.combat;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Read-only queries in logical world coordinates. Ties retain world insertion order.
 *
 * @author Simon Tian
 */
public final class HitDetection {
    public static final double BASE_BODY_RADIUS = 21;

    private HitDetection() {
    }

    public static double bodyRadius(Roach roach) {
        return BASE_BODY_RADIUS * roach.attributes().sizeScale();
    }

    /** Snapshot all centers in the closed disk before kills mutate the live population. */
    public static List<Roach> inRange(GameWorld world, double x, double y, double radius) {
        checkDisk(x, y, radius);
        return world.roaches().stream()
                .filter(roach -> Math.hypot(roach.x() - x, roach.y() - y) <= radius)
                .toList();
    }

    /** Evaluate eligibility against the current population at each bounce. */
    public static Optional<Roach> nearest(GameWorld world, double x, double y, double radius,
                                           Predicate<Roach> eligible) {
        checkDisk(x, y, radius);
        Roach nearest = null;
        double best = radius;
        for (var roach : world.roaches()) {
            double distance = Math.hypot(roach.x() - x, roach.y() - y);
            if (distance <= radius && (nearest == null || distance < best) && eligible.test(roach)) {
                nearest = roach;
                best = distance;
            }
        }
        return Optional.ofNullable(nearest);
    }

    /** Trace from the muzzle through the aim point to the edge of the playfield. */
    public static Optional<Roach> firstOnRay(GameWorld world, double x, double y, double aimX, double aimY) {
        return traceRay(world, x, y, aimX, aimY).target();
    }

    /**
     * The beam stops at first contact or at the boundary on a miss.
     *
     * @author Simon Tian
     */
    public record RayHit(Optional<Roach> target, double x, double y) {}

    public static RayHit traceRay(GameWorld world, double x, double y, double aimX, double aimY) {
        checkPoint(x, y);
        checkPoint(aimX, aimY);
        double dx = aimX - x;
        double dy = aimY - y;
        double length = Math.hypot(dx, dy);
        if (length == 0 || !Double.isFinite(length)) {
            throw new IllegalArgumentException("A ray requires a finite, nonzero direction");
        }
        dx /= length;
        dy /= length;
        double limit = Math.min(edgeDistance(x, dx, world.width()), edgeDistance(y, dy, world.height()));
        Roach first = null;
        double best = Double.POSITIVE_INFINITY;
        for (var roach : world.roaches()) {
            double rx = roach.x() - x;
            double ry = roach.y() - y;
            double radius = bodyRadius(roach);
            double perpendicular = rx * dy - ry * dx;
            if (Math.abs(perpendicular) > radius) {
                continue;
            }
            // Project the circle's chord onto the ray, including tangency and a muzzle inside it.
            double along = rx * dx + ry * dy;
            double halfChord = Math.sqrt(radius * radius - perpendicular * perpendicular);
            double entry = Math.max(0, along - halfChord);
            if (along + halfChord >= 0 && entry <= limit && entry < best) {
                first = roach;
                best = entry;
            }
        }
        double distance = Math.min(best, limit);
        return new RayHit(Optional.ofNullable(first), x + dx * distance, y + dy * distance);
    }

    private static double edgeDistance(double position, double direction, double extent) {
        if (direction == 0) {
            return Double.POSITIVE_INFINITY;
        }
        return direction > 0 ? (extent - position) / direction : -position / direction;
    }

    private static void checkDisk(double x, double y, double radius) {
        checkPoint(x, y);
        if (!Double.isFinite(radius) || radius < 0) {
            throw new IllegalArgumentException("Radius must be finite and non-negative");
        }
    }

    private static void checkPoint(double x, double y) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException("Coordinates must be finite");
        }
    }
}
