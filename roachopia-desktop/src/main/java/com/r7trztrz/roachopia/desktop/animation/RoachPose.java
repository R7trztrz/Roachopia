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
                        double reach, double signedLift, double antennaSweep) {
    public static final RoachPose REST = new RoachPose(1, 0, 0, 0, 0, 0, 0, 0, 0);

    /** Blend local offsets and small rotations, leaving world heading to the simulation. */
    RoachPose blendTo(RoachPose target, double weight) {
        if (weight <= 0) {
            return this;
        }
        if (weight >= 1) {
            return target;
        }
        return new RoachPose(
                bodyScale + (target.bodyScale - bodyScale) * weight,
                bodyRotation + (target.bodyRotation - bodyRotation) * weight,
                bodyOffsetY + (target.bodyOffsetY - bodyOffsetY) * weight,
                headRotation + (target.headRotation - headRotation) * weight,
                antennaU + (target.antennaU - antennaU) * weight,
                antennaV + (target.antennaV - antennaV) * weight,
                reach + (target.reach - reach) * weight,
                signedLift + (target.signedLift - signedLift) * weight,
                antennaSweep + (target.antennaSweep - antennaSweep) * weight);
    }

    public double legReach(int phaseGroup) {
        return phaseGroup == 0 ? reach : -reach;
    }

    public double legLift(int phaseGroup) {
        return Math.max(0, phaseGroup == 0 ? signedLift : -signedLift);
    }
}
