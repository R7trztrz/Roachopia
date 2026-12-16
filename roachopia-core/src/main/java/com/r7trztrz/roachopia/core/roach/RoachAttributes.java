package com.r7trztrz.roachopia.core.roach;

/**
 * Immutable movement capabilities and body scale, independent of artwork.
 * Speeds are in logical pixels per second and turn speed is in degrees per second.
 *
 * @author Simon Tian
 */
public record RoachAttributes(double walkSpeed, double runSpeed, double turnSpeed, double sizeScale) {
    public static final RoachAttributes DEFAULT = new RoachAttributes(80, 200, 360, 1.0);

    public RoachAttributes {
        requirePositive("walkSpeed", walkSpeed);
        requirePositive("runSpeed", runSpeed);
        requirePositive("turnSpeed", turnSpeed);
        requirePositive("sizeScale", sizeScale);
    }

    private static void requirePositive(String name, double value) {
        if (!Double.isFinite(value) || value <= 0) {
            throw new IllegalArgumentException(name + " must be finite and positive");
        }
    }
}
