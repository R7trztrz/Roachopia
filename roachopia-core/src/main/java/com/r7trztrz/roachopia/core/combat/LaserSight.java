package com.r7trztrz.roachopia.core.combat;

/**
 * Shared barrel placement in logical units. The aim point remains fixed when the
 * weapon flips near the right edge or the muzzle shifts near the bottom.
 *
 * @author Simon Tian
 */
public record LaserSight(double offsetX, double offsetY, double rearClearance) {
    public LaserSight {
        if (!Double.isFinite(offsetX) || offsetX <= 0 || !Double.isFinite(offsetY)
                || !Double.isFinite(rearClearance) || rearClearance < 0) {
            throw new IllegalArgumentException("Invalid muzzle placement");
        }
    }

    /**
     * Position of the muzzle before visual recoil.
     *
     * @author Simon Tian
     */
    public record Muzzle(double x, double y, boolean mirrored) {}

    public Muzzle at(double x, double y, double width, double height) {
        boolean mirror = x > width / 2 && x + offsetX + rearClearance > width;
        double offset = Math.min(offsetX, width / 2);
        return new Muzzle(x + (mirror ? -offset : offset),
                Math.max(0, Math.min(height - 12, y + offsetY)), mirror);
    }
}
