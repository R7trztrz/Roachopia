package com.r7trztrz.roachopia.core.behavior;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile.*;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.roach.RoachState;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static com.r7trztrz.roachopia.core.roach.RoachState.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the entire threat response with deterministic timing and headings.
 *
 * @author Simon Tian
 */
class StartleTest {
    private static final double EPSILON = 1e-8;

    @Test
    void pausesThenTurnsAwayFromTheOriginalThreatAndEscapes() {
        var roach = resident(IDLE, 1, 0);
        roach.observeMouse(501, 400);
        assertEquals(STARTLED, roach.state());
        advance(roach, 0.125);
        roach.clearMouse();
        roach.observeMouse(500, 401);
        advance(roach, 0.125);
        assertEquals(TURNING, roach.state());
        advance(roach, 0.25);
        assertEquals(90, Math.abs(DirectionSelector.shortestDelta(0, roach.heading())), EPSILON);
        roach.clearMouse();
        roach.observeMouse(499, 400);
        advance(roach, 0.25);
        assertEquals(ESCAPING, roach.state());
        assertEquals(180, roach.heading(), EPSILON);
        assertEquals(0, roach.distanceTraveled());
        advance(roach, 0.5);
        assertEquals(400, roach.x(), EPSILON);
        assertEquals(100, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void skipsAnUnnecessaryTurnAndWalksWithoutBrakingAfterEscape() {
        var roach = resident(RUNNING, 1, 0);
        roach.observeMouse(499, 400);
        assertEquals(STARTLED, roach.state());
        advance(roach, 1.5);
        assertEquals(WALKING, roach.state());
        assertEquals(0.25, roach.stateTime(), EPSILON);
        assertEquals(220, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void cooldownStartsAfterEscapeAndDoesNotRetryAnExistingEncounter() {
        var roach = resident(WALKING, 1, 0);
        roach.observeMouse(499, 400);
        advance(roach, 0.5);
        roach.clearMouse();
        roach.observeMouse(roach.x(), 400);
        assertEquals(ESCAPING, roach.state());
        advance(roach, 3.74);
        roach.clearMouse();
        roach.observeMouse(roach.x(), 400);
        assertEquals(WALKING, roach.state());
        advance(roach, 0.01);
        roach.observeMouse(roach.x(), 400);
        assertEquals(WALKING, roach.state());
        roach.clearMouse();
        roach.observeMouse(roach.x(), 400);
        assertEquals(STARTLED, roach.state());
    }

    @Test
    void wallEndsEscapeWithOneBrakeAndAnInwardTurn() {
        var roach = resident(WALKING, 1, 0);
        roach.reposition(1918, 400, 0);
        roach.observeMouse(1917, 400);
        advance(roach, 0.5);
        assertEquals(BRAKING, roach.state());
        assertEquals(1968, roach.x(), EPSILON);
        advance(roach, 0.15);
        assertEquals(TURNING, roach.state());
        roach.clearMouse();
        roach.observeMouse(1967, 400);
        assertEquals(TURNING, roach.state());
        advance(roach, 0.6);
        assertEquals(WALKING, roach.state());
        assertTrue(roach.x() < 1968);
    }

    @Test
    void disabledStartleAndRepeatedSamplesNeverInterruptMotion() {
        var roach = resident(WALKING, 0, 30);
        for (int i = 0; i < 60; i++) {
            roach.observeMouse(500, 400);
            advance(roach, 1.0 / 60);
        }
        assertEquals(WALKING, roach.state());
        assertEquals(80, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void deviationStaysWithinTheConfiguredConeAndOverlapHasAFiniteHeading() {
        for (double x : new double[]{499, 500}) {
            var roach = resident(WALKING, 1, 30);
            roach.observeMouse(x, 400);
            advance(roach, 0.8);
            assertEquals(ESCAPING, roach.state());
            assertTrue(Double.isFinite(roach.heading()));
            if (x < 500) {
                assertTrue(Math.abs(DirectionSelector.shortestDelta(0, roach.heading())) <= 30);
            }
        }
    }

    @Test
    void impactIgnoresMouseProbabilityButCannotInterruptEscapeOrCooldown() {
        var roach = resident(IDLE, 0, 0);
        roach.startleFromImpact(450, 400);
        assertEquals(STARTLED, roach.state());
        advance(roach, .25);
        assertEquals(ESCAPING, roach.state());
        roach.startleFromImpact(550, 400);
        advance(roach, 1);
        assertEquals(700, roach.x(), EPSILON);
        roach.startleFromImpact(650, 400);
        assertEquals(WALKING, roach.state());
        advance(roach, 3);
        roach.startleFromImpact(roach.x() + 10, 400);
        assertEquals(STARTLED, roach.state());
    }

    private Roach resident(RoachState initial, double probability, double deviation) {
        var interval = new DurationRange(10, 10);
        var walk = new Decisions(1, 0, 0, 0, 0);
        var profile = new BehaviorProfile(1, interval, interval, interval, 0.15,
                new Flight(true, 260, interval, 30),
                new Perception(120, 150, probability, 0.25, 3, new DurationRange(1, 1), deviation, 0),
                List.of(new TurnBand(15, 45, 1)), walk, walk);
        var roach = new Roach(new UUID(1, 2), RoachAttributes.DEFAULT,
                RoachAppearance.DEFAULT, 500, 400, 0, initial);
        roach.enableBehavior(profile, 42);
        return roach;
    }

    private void advance(Roach roach, double seconds) {
        roach.update(seconds, 2000, 800, 32, new Random(42));
    }
}
