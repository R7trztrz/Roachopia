package com.r7trztrz.roachopia.desktop.overlay;

/**
 * Tracks the center marker's pulse and circular hit area in logical pixels.
 *
 * @author Simon Tian
 */
final class OverlayMarker {
    private static final double PERIOD_SECONDS = 2.0;
    private double elapsedSeconds;

    void update(double deltaSeconds) {
        elapsedSeconds = (elapsedSeconds + deltaSeconds) % PERIOD_SECONDS;
    }

    double radius() {
        return 36 + 4 * Math.cos(2 * Math.PI * elapsedSeconds / PERIOD_SECONDS);
    }

    /** Both offsets are relative to the center of the canvas. */
    boolean contains(double dx, double dy) {
        double radius = radius();
        return dx * dx + dy * dy <= radius * radius;
    }
}
