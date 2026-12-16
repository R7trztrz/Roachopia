package com.r7trztrz.roachopia.core.roach;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks continuous movement, state timing and contact handling in logical pixels.
 *
 * @author Simon Tian
 */
class RoachMovementTest {
    private static final double EPSILON = 1e-8;
    private final Random random = new Random(42);

    @ParameterizedTest
    @CsvSource({"-32,100,0,48,100", "332,100,180,252,100",
            "150,-32,90,150,48", "150,232,270,150,152"})
    void entryUsesOnlyTheTimeNeededToClearTheEdge(double x, double y, double heading,
                                                  double expectedX, double expectedY) {
        var roach = Roach.entering(x, y, heading);
        roach.stopWalking();
        roach.update(0.5, 300, 200, 32, random);
        assertEquals(RoachState.ENTERING, roach.state());
        assertEquals(0.5, roach.stateTime());
        assertEquals(40, roach.distanceTraveled());
        roach.update(0.5, 300, 200, 32, random);
        assertEquals(RoachState.WALKING, roach.state());
        assertEquals(0.2, roach.stateTime(), EPSILON);
        assertEquals(80, roach.distanceTraveled(), EPSILON);
        assertEquals(expectedX, roach.x(), EPSILON);
        assertEquals(expectedY, roach.y(), EPSILON);
    }

    @Test
    void idleTimeAndMovementDistanceAreIndependent() {
        var attributes = new RoachAttributes(120, 350, 360, 1);
        var roach = new Roach(UUID.randomUUID(), attributes, RoachAppearance.DEFAULT,
                100, 100, 45, RoachState.IDLE);
        roach.update(2, 500, 500, 32, random);
        roach.stopWalking();
        assertEquals(2, roach.stateTime());
        assertEquals(0, roach.distanceTraveled());
        roach.startWalking();
        roach.update(1, 500, 500, 32, random);
        roach.startWalking();
        assertEquals(1, roach.stateTime());
        assertEquals(120, roach.distanceTraveled(), EPSILON);
        assertEquals(100 + 120 / Math.sqrt(2), roach.x(), EPSILON);
        assertEquals(roach.x(), roach.y(), EPSILON);
        roach.stopWalking();
        assertEquals(0, roach.stateTime());
        roach.update(0.5, 500, 500, 32, random);
        assertEquals(120, roach.distanceTraveled(), EPSILON);
        assertEquals(RoachState.IDLE, roach.state());
    }

    @Test
    void exactWallContactTurnsImmediatelyAndCarriesForwardRemainingDistance() {
        var roach = walking(260, 100, 0);
        roach.update(0.1, 300, 200, 32, random);
        assertEquals(268, roach.x(), EPSILON);
        assertTrue(roach.heading() > 90 && roach.heading() < 270);
        roach.update(0.1, 300, 200, 32, random);
        assertEquals(8, Math.hypot(roach.x() - 268, roach.y() - 100), EPSILON);
        assertEquals(16, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void cornerTurnPointsInwardOnBothAxes() {
        var roach = walking(266, 166, 45);
        roach.update(0.1, 300, 200, 32, random);
        assertTrue(roach.heading() > 180 && roach.heading() < 270);
        assertTrue(roach.x() < 268 && roach.y() < 168);
        assertEquals(8 - Math.sqrt(8), Math.hypot(roach.x() - 268, roach.y() - 168), EPSILON);
    }

    private Roach walking(double x, double y, double heading) {
        return new Roach(UUID.randomUUID(), RoachAttributes.DEFAULT, RoachAppearance.DEFAULT,
                x, y, heading, RoachState.WALKING);
    }
}
