package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.combat.HitDetection;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Read-only pickup queries shared by the simulation and developer guides.
 * Traversing the ground backwards gives the last drawn body priority on ties.
 *
 * @author Simon Tian
 */
public final class CollectionTargeting {
    public static final double PICKUP_RADIUS = 16;

    private CollectionTargeting() {
    }

    /**
     * A grab can target settled bodies or one live fallback, never both.
     * The caller applies startle immunity and cooldown when executing the grab.
     *
     * @author Simon Tian
     */
    public record GrabTargets(List<Corpse> bodies, Optional<Roach> startleTarget) {
        public GrabTargets {
            bodies = List.copyOf(bodies);
        }
    }

    public static GrabTargets grab(GameWorld world, ToolSpec.GrabSpec spec, double x, double y) {
        double reach = spec.radius() + PICKUP_RADIUS;
        var targets = new ArrayList<Corpse>();
        var bodies = world.corpses();
        for (int i = bodies.size() - 1; i >= 0 && targets.size() < spec.capacity(); i--) {
            var body = bodies.get(i);
            if (world.isCollectible(body) && Math.hypot(body.x() - x, body.y() - y) <= reach) {
                targets.add(body);
            }
        }
        return new GrabTargets(targets, targets.isEmpty()
                ? HitDetection.nearest(world, x, y, reach, ignored -> true) : Optional.empty());
    }

    /** Distance from the start of a sweep to the first contact with a body.
     * @author Simon Tian
     */
    private record Contact(Corpse body, double distance) {
    }

    /** A zero-length segment is the initial press. Subsequent segments use the remaining capacity. */
    public static List<Corpse> scoop(GameWorld world, ToolSpec.ScoopSpec spec, int carried,
                                     double x, double y, double endX, double endY) {
        if (carried < 0) {
            throw new IllegalArgumentException("Negative cargo count");
        }
        if (carried >= spec.capacity()) {
            return List.of();
        }
        double dx = endX - x;
        double dy = endY - y;
        double length = Math.hypot(dx, dy);
        double ux = length == 0 ? 1 : dx / length;
        double uy = length == 0 ? 0 : dy / length;
        double reach = spec.radius() + PICKUP_RADIUS;
        var contacts = new ArrayList<Contact>();
        var bodies = world.corpses();
        for (int i = bodies.size() - 1; i >= 0; i--) {
            var body = bodies.get(i);
            if (!world.isCollectible(body)) {
                continue;
            }
            double offsetX = body.x() - x;
            double offsetY = body.y() - y;
            double side = offsetX * uy - offsetY * ux;
            if (Math.abs(side) > reach) {
                continue;
            }
            double along = offsetX * ux + offsetY * uy;
            double half = Math.sqrt(reach * reach - side * side);
            if (along + half >= 0 && along - half <= length) {
                contacts.add(new Contact(body, Math.max(0, along - half)));
            }
        }
        // Stable sorting preserves draw order for simultaneous contacts.
        contacts.sort(Comparator.comparingDouble(Contact::distance));
        return contacts.stream().limit(spec.capacity() - carried).map(Contact::body).toList();
    }

    /** Find the first instant a stationary body is both settled and within the moving nozzle's reach. */
    static double nextContact(GameWorld world, ToolSpec.VacuumSpec spec, double x, double y,
                              double endX, double endY, double remaining) {
        if (remaining <= 0) {
            return Double.POSITIVE_INFINITY;
        }
        double dx = endX - x;
        double dy = endY - y;
        double length = Math.hypot(dx, dy);
        double reach = spec.radius() + PICKUP_RADIUS;
        double earliest = Double.POSITIVE_INFINITY;
        for (var body : world.corpses()) {
            double ox = body.x() - x;
            double oy = body.y() - y;
            double delay = Math.max(0, body.deathTimeSeconds() + Corpse.DEATH_DURATION_SECONDS - world.gameTimeSeconds());
            if (delay > remaining) {
                continue;
            }
            if (length == 0) {
                if (Math.hypot(ox, oy) > reach) {
                    continue;
                }
            } else {
                double side = (ox * dy - oy * dx) / length;
                if (Math.abs(side) > reach) {
                    continue;
                }
                double along = (ox * dx + oy * dy) / length;
                double half = Math.sqrt(reach * reach - side * side);
                delay = Math.max(delay, (along - half) / length * remaining);
                if (delay > (along + half) / length * remaining) {
                    continue;
                }
            }
            // Move past a rounded entry point instead of scheduling a zero-length slice.
            if (delay <= remaining) {
                earliest = Math.min(earliest, Math.max(1e-10, delay));
            }
        }
        return earliest;
    }

    public static Optional<Corpse> vacuum(GameWorld world, ToolSpec.VacuumSpec spec, double x, double y) {
        Corpse nearest = null;
        double best = spec.radius() + PICKUP_RADIUS;
        var bodies = world.corpses();
        for (int i = bodies.size() - 1; i >= 0; i--) {
            var body = bodies.get(i);
            double distance = Math.hypot(body.x() - x, body.y() - y);
            if (world.isCollectible(body) && distance <= best && (nearest == null || distance < best)) {
                nearest = body;
                best = distance;
            }
        }
        return Optional.ofNullable(nearest);
    }
}
