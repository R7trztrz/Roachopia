package com.r7trztrz.roachopia.core.cleaning;

import com.r7trztrz.roachopia.core.entity.Stain;

/**
 * Shared contact geometry for swipes, sprays and powered brushes.
 *
 * @author Simon Tian
 */
final class CleaningTargeting {
    private static final double STAIN_RADIUS_RATIO = .25;

    private CleaningTargeting() {
    }

    private static double reach(Stain stain, double radius) {
        return radius + stain.size() * STAIN_RADIUS_RATIO;
    }

    // The dense center of the artwork spans half its width, excluding scattered droplets.
    static boolean inside(Stain stain, double radius, double x, double y) {
        return Math.hypot(x - stain.x(), y - stain.y()) <= reach(stain, radius);
    }

    /** Clip the segment to the circle, including sweeps with both endpoints outside. */
    static double coverage(Stain stain, double radius, double x, double y, double dx, double dy) {
        return overlap(stain, radius, x, y, dx, dy, false);
    }

    static double beforeEntry(Stain stain, double radius, double x, double y, double endX, double endY) {
        return overlap(stain, radius, x, y, endX - x, endY - y, true);
    }

    private static double overlap(Stain stain, double radius, double x, double y, double dx, double dy,
                                  boolean entryOnly) {
        double length = Math.hypot(dx, dy);
        if (length == 0) {
            return inside(stain, radius, x, y) ? 1 : 0;
        }
        double along = ((stain.x() - x) * dx + (stain.y() - y) * dy) / length;
        double side = ((stain.x() - x) * dy - (stain.y() - y) * dx) / length;
        double reach = reach(stain, radius);
        if (Math.abs(side) >= reach) {
            return 0;
        }
        double half = Math.sqrt(reach * reach - side * side);
        double start = Math.max(0, along - half);
        return entryOnly ? start / length : Math.max(0, Math.min(length, along + half) - start) / length;
    }
}
