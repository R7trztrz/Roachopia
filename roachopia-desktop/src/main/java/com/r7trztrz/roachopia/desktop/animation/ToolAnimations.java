package com.r7trztrz.roachopia.desktop.animation;

import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.Map;
import java.util.Set;

/**
 * Visual-only tool parameters. The combat definition remains the sole source of impact timing.
 *
 * @author Simon Tian
 */
public record ToolAnimations(int schemaVersion, double impactSeconds, Impact impact, Spray spray, Laser laser,
                             Cleaning cleaning, Tweezers tweezers, Tongs tongs, Scoop scoop, Vacuum vacuum,
                             Map<ToolId, Strike> strikes) {
    public ToolAnimations {
        strikes = Map.copyOf(strikes);
        if (schemaVersion != 1 || impact == null || spray == null || laser == null || cleaning == null
                || tweezers == null || tongs == null || scoop == null || vacuum == null
                || !Double.isFinite(impactSeconds) || impactSeconds <= 0
                || !strikes.keySet().equals(Set.of(ToolId.SLIPPER, ToolId.SWATTER, ToolId.ELECTRIC_SWATTER))) {
            throw new IllegalArgumentException("Invalid tool animation manifest");
        }
    }

    /**
     * Shared spark and electric strike geometry, independent of the damage radius.
     *
     * @author Simon Tian
     */
    public record Impact(int sparks, double startRadius, double expansion, double sparkLength,
                         int arcs, double arcRadius, double flickerSeconds) {
        public Impact {
            if (sparks < 1 || sparks > 128 || arcs < 1 || arcs > 128 || !positive(startRadius)
                    || !positive(expansion) || !positive(sparkLength) || !positive(arcRadius)
                    || !positive(flickerSeconds)) {
                throw new IllegalArgumentException("Invalid impact animation");
            }
        }
    }

    /**
     * Cleaning feedback is independent of stroke thresholds and cleaning power.
     *
     * @author Simon Tian
     */
    public record Cleaning(double particleSeconds, double recoilSeconds, double scrubDegreesPerSecond,
                           int foamCount, int mistCount, double recoilAmount, int arcCount, double arcDegrees,
                           Compression tissue, Compression sponge, Compression brush,
                           double shakeRate, double shakeDistance) {
        /**
         * Independent horizontal and vertical pressure scales.
         *
         * @author Simon Tian
         */
        public record Compression(double scaleX, double scaleY) {
            public Compression {
                if (!positive(scaleX) || !positive(scaleY)) {
                    throw new IllegalArgumentException("Invalid compression");
                }
            }
        }

        public Cleaning {
            if (!positive(particleSeconds) || !positive(recoilSeconds) || !positive(scrubDegreesPerSecond)
                    || foamCount < 1 || foamCount > 256 || mistCount < 1 || mistCount > 256
                    || arcCount < 1 || arcCount > 64 || !positive(arcDegrees) || arcDegrees > 360
                    || tissue == null || sponge == null || brush == null || !positive(shakeRate)
                    || !nonNegative(shakeDistance) || !nonNegative(recoilAmount)) {
                throw new IllegalArgumentException("Invalid cleaning animation");
            }
        }
    }

    /**
     * Jaw closure is visual only. The pickup decision occurs on the press.
     *
     * @author Simon Tian
     */
    public record Tweezers(double closeSeconds, double loadedDegrees, double emptyDegrees, double carriedSize) {
        public Tweezers {
            if (!positive(closeSeconds) || !positive(loadedDegrees) || !positive(emptyDegrees)
                    || loadedDegrees > emptyDegrees || !positive(carriedSize)) {
                throw new IllegalArgumentException("Invalid tweezer animation");
            }
        }
    }

    /**
     * The jaw width is a fraction of the open width. Spacing applies only to paired cargo.
     *
     * @author Simon Tian
     */
    public record Tongs(double closeSeconds, double closedWidth, double carriedSize,
                        double spacingX, double spacingY) {
        public Tongs {
            if (!positive(closeSeconds) || !positive(closedWidth) || closedWidth > 1
                    || !positive(carriedSize) || !positive(spacingX) || !Double.isFinite(spacingY)) {
                throw new IllegalArgumentException("Invalid tong animation");
            }
        }
    }

    /**
     * Controls the visual lift and cargo sprite scale independently of pickup reach.
     *
     * @author Simon Tian
     */
    public record Scoop(double liftSeconds, double tiltDegrees, double carriedSize) {
        public Scoop {
            if (!positive(liftSeconds) || !Double.isFinite(tiltDegrees) || !positive(carriedSize)) {
                throw new IllegalArgumentException("Invalid scoop animation");
            }
        }
    }

    /**
     * Intake travel and airflow are cosmetic and never gate the next transfer.
     *
     * @author Simon Tian
     */
    public record Vacuum(double travelSeconds, double spinDegrees, double flowSeconds, double flowRadius,
                         double ejectSeconds, double ejectHeight, double bounceHeight) {
        public Vacuum {
            if (!positive(travelSeconds) || !positive(spinDegrees) || !positive(flowSeconds)
                    || !positive(flowRadius) || !positive(ejectSeconds) || !positive(ejectHeight)
                    || !positive(bounceHeight) || bounceHeight >= ejectHeight) {
                throw new IllegalArgumentException("Invalid vacuum animation");
            }
        }
    }

    private static boolean nonNegative(double value) {
        return Double.isFinite(value) && value >= 0;
    }

    private static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }

    /**
     * Beam and recoil timings are visual only. Bounce timing belongs to the tool catalog.
     *
     * @author Simon Tian
     */
    public record Laser(double beamSeconds, double arcSeconds, double flashSeconds, double recoilSeconds,
                        double recoilDistance, double recoilDegrees, double barrelDegrees,
                        double flashRadius, double flickerSeconds, double arcJitter) {
        public Laser {
            if (!positive(flashRadius) || !positive(flickerSeconds) || !positive(arcJitter)
                    || !positive(beamSeconds) || !positive(arcSeconds) || !positive(flashSeconds)
                    || !positive(recoilSeconds) || !Double.isFinite(recoilDistance) || recoilDistance < 0
                    || !Double.isFinite(recoilDegrees) || !Double.isFinite(barrelDegrees)) {
                throw new IllegalArgumentException("Invalid laser animation");
            }
        }
    }

    /**
     * Visual mist only. Contact geometry belongs to the combat catalog.
     *
     * @author Simon Tian
     */
    public record Spray(int particles, double travelSeconds, double spread, double shakeDegrees,
                        double shakeRate, double initialRadius, double growth) {
        public Spray {
            if (particles <= 0 || particles > 1000 || !positive(initialRadius) || !positive(growth)
                    || !positive(shakeRate) || !Double.isFinite(travelSeconds) || travelSeconds <= 0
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
