package com.r7trztrz.roachopia.desktop.overlay;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks marker animation and hit testing without starting JavaFX.
 *
 * @author Simon Tian
 */
class OverlayMarkerTest {
    @Test
    void hitAreaFollowsTheVisibleRadius() {
        OverlayMarker marker = new OverlayMarker();
        assertEquals(40, marker.radius());
        assertTrue(marker.contains(24, 32));
        assertFalse(marker.contains(35, 35));

        marker.update(1);
        assertEquals(32, marker.radius());
        assertFalse(marker.contains(24, 32));
        assertTrue(marker.contains(0, -32));
    }

    @Test
    void zeroDeltaPreservesPhaseAndOnePeriodRestoresIt() {
        OverlayMarker marker = new OverlayMarker();
        marker.update(0.5);
        double radius = marker.radius();
        marker.update(0);
        assertEquals(radius, marker.radius());
        for (int i = 0; i < 120; i++) {
            marker.update(1.0 / 60);
        }
        assertEquals(radius, marker.radius(), 1e-10);
    }
}
