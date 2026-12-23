package com.r7trztrz.roachopia.desktop.animation;

import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.Map;
import java.util.Set;

/**
 * Visual-only tool parameters. The combat definition remains the sole source of impact timing.
 *
 * @author Simon Tian
 */
public record ToolAnimations(int schemaVersion, double impactSeconds, Spray spray,
                             Map<ToolId, Strike> strikes) {
    public ToolAnimations {
        strikes = Map.copyOf(strikes);
        if (schemaVersion != 1 || spray == null || !Double.isFinite(impactSeconds) || impactSeconds <= 0
                || !strikes.keySet().equals(Set.of(ToolId.SLIPPER, ToolId.SWATTER, ToolId.ELECTRIC_SWATTER))) {
            throw new IllegalArgumentException("Invalid tool animation manifest");
        }
    }

    /**
     * Visual mist only. Contact geometry belongs to the combat catalog.
     *
     * @author Simon Tian
     */
    public record Spray(int particles, double travelSeconds, double spread, double shakeDegrees) {
        public Spray {
            if (particles <= 0 || !Double.isFinite(travelSeconds) || travelSeconds <= 0
                    || !Double.isFinite(spread) || spread < 0
                    || !Double.isFinite(shakeDegrees) || shakeDegrees < 0) {
                throw new IllegalArgumentException("Invalid spray animation");
            }
        }
    }

    /**
     * Heights use logical pixels, angles use degrees and recovery starts at impact.
     *
     * @author Simon Tian
     */
    public record Strike(double liftHeight, double liftDegrees, double liftScale,
                         double reboundDegrees, double impactScale, double recoverySeconds) {
        public Strike {
            if (!Double.isFinite(liftHeight) || liftHeight < 0 || !Double.isFinite(liftDegrees)
                    || !Double.isFinite(reboundDegrees) || !Double.isFinite(liftScale) || liftScale <= 0
                    || !Double.isFinite(impactScale) || impactScale <= 0
                    || !Double.isFinite(recoverySeconds) || recoverySeconds <= 0) {
                throw new IllegalArgumentException("Invalid strike animation");
            }
        }

        public Pose sample(double elapsed, double delay) {
            if (elapsed < delay) {
                double lift = Math.sin(Math.PI * Math.max(0, elapsed) / delay);
                return new Pose(liftHeight * lift, liftDegrees * lift, 1 + (liftScale - 1) * lift);
            }
            double rebound = Math.max(0, 1 - (elapsed - delay) / recoverySeconds);
            return new Pose(0, reboundDegrees * rebound, 1 + (impactScale - 1) * rebound);
        }
    }

    /**
     * A transform about the configured tool pivot.
     *
     * @author Simon Tian
     */
    public record Pose(double lift, double degrees, double scale) {
        public static final Pose REST = new Pose(0, 0, 1);
    }
}
