package com.r7trztrz.roachopia.desktop.animation;

/**
 * One frame shared by the outline and artwork passes. Rotations are in degrees,
 * offsets in design units. Opposite leg groups use opposite signed reach and
 * lift phases. Only the group with a positive lift phase raises its feet.
 *
 * @author Simon Tian
 */
public record RoachPose(double bodyScale, double bodyRotation, double bodyOffsetY,
                        double headRotation, double antennaU, double antennaV,
                        double reach, double signedLift) {
    public static final RoachPose REST = new RoachPose(1, 0, 0, 0, 0, 0, 0, 0);

    public double legReach(int phaseGroup) {
        return phaseGroup == 0 ? reach : -reach;
    }

    public double legLift(int phaseGroup) {
        return Math.max(0, phaseGroup == 0 ? signedLift : -signedLift);
    }
}
