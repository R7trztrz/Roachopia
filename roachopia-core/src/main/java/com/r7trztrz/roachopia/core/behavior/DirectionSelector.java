package com.r7trztrz.roachopia.core.behavior;

import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Chooses signed clockwise turns in world coordinates. Positive Y points down.
 *
 * @author Simon Tian
 */
public final class DirectionSelector {
    private DirectionSelector() {
    }

    /** Both inputs are headings in degrees. Retain the sign of exact half turns. */
    public static double shortestDelta(double from, double to) {
        double delta = (to - from) % 360;
        if (delta > 180) {
            return delta - 360;
        }
        return delta < -180 ? delta + 360 : delta;
    }

    static double randomTurn(List<BehaviorProfile.TurnBand> bands, RandomGenerator random) {
        long total = 0;
        for (var band : bands) {
            total += band.weight();
        }
        long ticket = random.nextLong(total);
        for (var band : bands) {
            ticket -= band.weight();
            if (ticket < 0) {
                double angle = band.minDegrees() == band.maxDegrees() ? band.minDegrees()
                        : random.nextDouble(band.minDegrees(), band.maxDegrees());
                return random.nextBoolean() ? angle : -angle;
            }
        }
        throw new IllegalStateException("No selectable turn band");
    }

    /** Aim into the middle half of the available area, including at corners. */
    public static double inwardHeading(double x, double y, double radius, double maxX, double maxY,
                                       RandomGenerator random) {
        double targetX = radius + (maxX - radius) * (0.25 + random.nextDouble() * 0.5);
        double targetY = radius + (maxY - radius) * (0.25 + random.nextDouble() * 0.5);
        return Math.toDegrees(Math.atan2(targetY - y, targetX - x));
    }
}
