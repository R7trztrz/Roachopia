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
 * Tests flight decisions, edge landings and cooldowns using simulation time.
 *
 * @author Simon Tian
 */
class FlightTest {
    private static final double EPSILON = 1e-8;

    @Test
    void voluntaryFlightWorksFromRestAndWalkingAndConsumesLeftoverTime() {
        for (var initial : List.of(IDLE, WALKING)) {
            var roach = resident(initial, true);
            advance(roach, 1.5);
            assertEquals(FLYING, roach.state());
            assertEquals(1, roach.flightDuration());
            assertEquals(0.5, roach.stateTime(), EPSILON);
            assertEquals((initial == IDLE ? 0 : 80) + 130, roach.distanceTraveled(), EPSILON);
            advance(roach, 0.75);
            assertEquals(WALKING, roach.state());
            assertEquals(0.25, roach.stateTime(), EPSILON);
            assertEquals((initial == IDLE ? 0 : 80) + 260 + 20, roach.distanceTraveled(), EPSILON);
        }
    }

    @Test
    void voluntaryLandingBlocksEscapeFlightButNotGroundEscape() {
        var roach = resident(IDLE, true);
        advance(roach, 1.25);
        roach.observeMouse(roach.x() - 1, 400);
        assertEquals(FLYING, roach.state());
        advance(roach, 0.75);
        roach.clearMouse();
        roach.observeMouse(roach.x() - 1, 400);
        advance(roach, 0.25);
        assertEquals(ESCAPING, roach.state());
    }

    @Test
    void escapeFlightTurnsAwayThenStartsBothCooldownsOnLanding() {
        var roach = resident(IDLE, true);
        roach.observeMouse(501, 400);
        advance(roach, 0.75);
        assertEquals(FLYING, roach.state());
        assertEquals(180, roach.heading(), EPSILON);
        advance(roach, 1);
        assertEquals(240, roach.x(), EPSILON);
        assertEquals(WALKING, roach.state());
        roach.clearMouse();
        roach.observeMouse(241, 400);
        assertEquals(WALKING, roach.state());
        advance(roach, 1);
        assertEquals(WALKING, roach.state());
        advance(roach, 1);
        assertEquals(FLYING, roach.state());
    }

    @Test
    void disabledFlightRemovesBothRoutes() {
        var roach = resident(IDLE, false);
        advance(roach, 1);
        assertEquals(WALKING, roach.state());
        roach.observeMouse(499, 400);
        advance(roach, 0.25);
        assertEquals(ESCAPING, roach.state());
    }

    @Test
    void edgeShortensFlightAndTurnsInPlaceWithoutBraking() {
        var roach = resident(IDLE, true);
        roach.reposition(1838, 400, 0);
        advance(roach, 1.25);
        assertEquals(FLYING, roach.state());
        assertEquals(0.5, roach.flightDuration(), EPSILON);
        advance(roach, 0.25);
        assertEquals(TURNING, roach.state());
        assertEquals(1968, roach.x(), EPSILON);
        assertEquals(130, roach.distanceTraveled(), EPSILON);
        advance(roach, 0.6);
        assertEquals(WALKING, roach.state());
        assertTrue(roach.x() < 1968);
    }

    @Test
    void flightIsIndependentOfFrameRate() {
        for (int fps : new int[]{30, 60}) {
            var roach = resident(IDLE, true);
            for (int frame = 0; frame < 2 * fps; frame++) {
                advance(roach, 1.0 / fps);
            }
            assertEquals(WALKING, roach.state());
            assertEquals(260, roach.distanceTraveled(), EPSILON);
        }
    }

    private Roach resident(RoachState initial, boolean enabled) {
        var second = new DurationRange(1, 1);
        var weights = new Decisions(1, 0, 0, 0, 99);
        var profile = new BehaviorProfile(1, second, second, second, 0.15,
                new Flight(enabled, 260, second, 2),
                new Perception(120, 150, 1, 0.25, 3, second, 0, 1),
                List.of(new TurnBand(15, 45, 1)), weights, weights);
        var roach = new Roach(new UUID(1, 2), RoachAttributes.DEFAULT,
                RoachAppearance.DEFAULT, 500, 400, 0, initial);
        roach.enableBehavior(profile, 42);
        return roach;
    }

    private void advance(Roach roach, double seconds) {
        roach.update(seconds, 2000, 800, 32, new Random(42));
    }
}
