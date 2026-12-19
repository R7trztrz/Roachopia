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
                        double reach, double signedLift, double antennaSweep,
                        double bodyScaleY, double antennaDrop, double startle, FlightPose flight) {
    /** Most poses use uniform scaling and no vertical antenna deflection. */
    public RoachPose(double bodyScale, double bodyRotation, double bodyOffsetY,
                     double headRotation, double antennaU, double antennaV,
                     double reach, double signedLift, double antennaSweep) {
        this(bodyScale, bodyRotation, bodyOffsetY, headRotation, antennaU, antennaV,
                reach, signedLift, antennaSweep, bodyScale, 0, 0, FlightPose.FOLDED);
    }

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
                antennaSweep + (target.antennaSweep - antennaSweep) * weight,
                bodyScaleY + (target.bodyScaleY - bodyScaleY) * weight,
                antennaDrop + (target.antennaDrop - antennaDrop) * weight,
                startle + (target.startle - startle) * weight,
                flight.blendTo(target.flight, weight));
    }

    public double legReach(int phaseGroup) {
        return phaseGroup == 0 ? reach : -reach;
    }

    public double legLift(int phaseGroup) {
        return Math.max(0, phaseGroup == 0 ? signedLift : -signedLift);
    }
}
