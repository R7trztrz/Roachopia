package com.r7trztrz.roachopia.desktop.animation;

/**
 * Wing articulation in degrees and normalized flight offsets. The covers open
 * before the membranes unfold, and close only after the feet touch down.
 *
 * @author Simon Tian
 */
public record FlightPose(double coverAngle, double spread, double beat, double lift, double altitude) {
    public static final FlightPose FOLDED = new FlightPose(0, 0, 0, 0, 0);

    static FlightPose sample(double progress, double seconds) {
        double edge = Math.min(progress, 1 - progress);
        double open = ease(edge * 8);
        double spread = ease((edge - 0.055) * 8);
        double lift = ease((edge - 0.12) * 5);
        // Keep wingbeats at six per second even during short flights near a wall.
        double beat = Math.sin(2 * Math.PI * 6 * seconds);
        double altitude = lift * (1 + 0.06 * Math.cos(2 * Math.PI * 4 * progress));
        return new FlightPose(open * (38 + beat * 2), spread, beat, lift, altitude);
    }

    private static double ease(double value) {
        double t = Math.max(0, Math.min(value, 1));
        return t * t * (3 - 2 * t);
    }

    FlightPose blendTo(FlightPose target, double weight) {
        if (this == target) {
            return this;
        }
        return new FlightPose(coverAngle + (target.coverAngle - coverAngle) * weight,
                spread + (target.spread - spread) * weight,
                beat + (target.beat - beat) * weight,
                lift + (target.lift - lift) * weight,
                altitude + (target.altitude - altitude) * weight);
    }
}
