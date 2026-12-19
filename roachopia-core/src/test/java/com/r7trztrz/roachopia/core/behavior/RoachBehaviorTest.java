package com.r7trztrz.roachopia.core.behavior;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile.*;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.random.RandomGenerator;

import static com.r7trztrz.roachopia.core.roach.RoachState.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks autonomous timing, selection and motion using simulated time only.
 *
 * @author Simon Tian
 */
class RoachBehaviorTest {
    private static final Decisions WALK = new Decisions(1, 0, 0, 0, 0);
    private static final Decisions REST = new Decisions(0, 0, 1, 0, 0);
    private static final DurationRange SECOND = new DurationRange(1, 1);
    private static final double EPSILON = 1e-8;

    @Test
    void entryDoesNotConsumeTheFirstWalkAndIdleDoesNotMove() {
        var world = world(profile(SECOND, REST));
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(-32, 100, 0);
        world.update(0.7);
        assertEquals(ENTERING, roach.state());
        world.update(0.6);
        assertEquals(WALKING, roach.state());
        assertEquals(0.5, roach.stateTime(), EPSILON);
        world.update(0.75);
        assertEquals(IDLE, roach.state());
        assertEquals(0.25, roach.stateTime(), EPSILON);
        assertEquals(144, roach.distanceTraveled(), EPSILON);
        world.update(0);
        world.resize(600, 500);
        world.update(0.25);
        assertEquals(112, roach.x(), EPSILON);
        assertEquals(144, roach.distanceTraveled(), EPSILON);
        world.update(0.75);
        assertEquals(WALKING, roach.state());
        assertEquals(0.25, roach.stateTime(), EPSILON);
        assertEquals(164, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void consumesMultipleDecisionsWithinOneFrame() {
        var world = world(profile(SECOND, REST));
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(80, 100, 0);
        world.update(5.125);
        assertEquals(IDLE, roach.state());
        assertEquals(0.125, roach.stateTime(), EPSILON);
        assertEquals(240, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void repeatedWalkDoesNotRestartStateClockAndManualStopsGetAFullInterval() {
        var world = world(profile(SECOND, WALK));
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(80, 100, 0);
        world.update(2.75);
        assertEquals(2.75, roach.stateTime(), EPSILON);
        roach.stopWalking();
        world.update(0.5);
        assertEquals(IDLE, roach.state());
        world.update(0.5);
        assertEquals(WALKING, roach.state());
        assertEquals(0, roach.stateTime(), EPSILON);
    }

    @Test
    void drawsOnlyAtDecisionBoundariesWithRelativeWeights() {
        var profile = profile(SECOND, new Decisions(30, 40, 22, 7, 1));
        var random = new Tickets();
        var behavior = new RoachBehavior(profile, random);
        behavior.schedule(WALKING);
        assertEquals(WALKING, behavior.advance(WALKING, 0.5));
        assertEquals(0, random.ticket);
        int rests = 0;
        int turns = 0;
        int runs = 0;
        int flights = 0;
        for (int i = 0; i < 100; i++) {
            var next = behavior.advance(WALKING, behavior.remainingSeconds());
            if (next == IDLE) {
                rests++;
            } else if (next == TURNING) {
                turns++;
            } else if (next == RUNNING) {
                runs++;
            } else if (next == FLYING) {
                flights++;
            }
            if (next != WALKING) {
                behavior.schedule(WALKING);
            }
        }
        assertEquals(22, rests);
        assertEquals(40, turns);
        assertEquals(7, runs);
        assertEquals(1, flights);
        assertEquals(100, random.ticket);
    }

    @Test
    void seededPopulationFollowsTheSamePathsAtThirtyAndSixtyFps() {
        var profile = profile(new DurationRange(0.25, 1.5), new Decisions(3, 4, 2, 3, 0));
        var slow = world(profile);
        var fast = world(profile);
        for (int i = 0; i < 12; i++) {
            slow.spawnRoach().orElseThrow();
            fast.spawnRoach().orElseThrow();
        }
        boolean mixed = false;
        for (int frame = 0; frame < 900; frame++) {
            slow.update(1.0 / 30);
            fast.update(1.0 / 60);
            fast.update(1.0 / 60);
            int idle = 0;
            for (int i = 0; i < slow.roaches().size(); i++) {
                Roach a = slow.roaches().get(i);
                Roach b = fast.roaches().get(i);
                assertEquals(a.state(), b.state());
                assertEquals(a.stateTime(), b.stateTime(), EPSILON);
                assertEquals(a.distanceTraveled(), b.distanceTraveled(), EPSILON);
                assertEquals(a.x(), b.x(), EPSILON);
                assertEquals(a.y(), b.y(), EPSILON);
                assertEquals(a.heading(), b.heading(), EPSILON);
                if (a.state() == IDLE) {
                    idle++;
                }
            }
            mixed |= idle > 0 && idle < slow.roaches().size();
        }
        assertTrue(mixed);
    }

    @Test
    void shortestTurnCrossesZeroInEitherDirection() {
        assertEquals(20, DirectionSelector.shortestDelta(350, 10));
        assertEquals(-20, DirectionSelector.shortestDelta(10, 350));
        assertEquals(90, DirectionSelector.shortestDelta(225, -45));
        assertEquals(-180, DirectionSelector.shortestDelta(180, 0));
    }

    @Test
    void voluntaryTurnPivotsThenUsesRemainingFrameTimeForWalking() {
        var base = profile(SECOND, new Decisions(0, 1, 0, 0, 0));
        var settings = new BehaviorProfile(1, SECOND, SECOND, SECOND, 0.15, base.flight(),
                base.perception(), List.of(new TurnBand(90, 90, 1)), base.walkDecisions(), WALK);
        var world = world(settings);
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(80, 150, 0);
        world.update(1);
        assertEquals(TURNING, roach.state());
        double angle = roach.turnAngle();
        assertEquals(90, Math.abs(angle));
        world.update(0.125);
        assertEquals(160, roach.x(), EPSILON);
        assertEquals(150, roach.y(), EPSILON);
        assertEquals(80, roach.distanceTraveled(), EPSILON);
        assertEquals(angle / 2, DirectionSelector.shortestDelta(0, roach.heading()), EPSILON);
        world.update(0.225);
        assertEquals(WALKING, roach.state());
        assertEquals(0.1, roach.stateTime(), EPSILON);
        assertEquals(88, roach.distanceTraveled(), EPSILON);
        assertEquals(150 + Math.signum(angle) * 8, roach.y(), EPSILON);
    }

    @Test
    void contactPreemptsDecisionAndFacesInwardAtCorners() {
        var world = world(profile(SECOND, REST));
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(368, 288, 0);
        world.update(1);
        assertEquals(TURNING, roach.state());
        assertEquals(0, roach.heading());
        double seconds = Math.abs(roach.turnAngle()) / roach.attributes().turnSpeed();
        world.update(seconds);
        assertEquals(448, roach.x(), EPSILON);
        assertEquals(288, roach.y(), EPSILON);
        assertEquals(80, roach.distanceTraveled(), EPSILON);
        world.update(0.1);
        assertTrue(roach.x() < 448 && roach.y() < 288);
    }

    @Test
    void idleCanChooseATurnBeforeWalking() {
        var base = profile(SECOND, REST);
        var settings = new BehaviorProfile(1, SECOND, SECOND, SECOND, 0.15, base.flight(),
                base.perception(), List.of(new TurnBand(90, 90, 1)), REST, new Decisions(0, 1, 0, 0, 0));
        var world = world(settings);
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(80, 150, 0);
        world.update(2.125);
        assertEquals(TURNING, roach.state());
        assertEquals(80, roach.distanceTraveled(), EPSILON);
        world.update(0.125);
        assertEquals(WALKING, roach.state());
    }

    @Test
    void resumesWalkingImmediatelyAfterRunWithinOneUpdate() {
        var world = world(profile(SECOND, new Decisions(0, 0, 0, 1, 0)));
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(60, 150, 0);
        world.update(2.25);
        assertEquals(WALKING, roach.state());
        assertEquals(0.25, roach.stateTime(), EPSILON);
        assertEquals(80 + 200 + 20, roach.distanceTraveled(), EPSILON);
        assertEquals(360, roach.x(), EPSILON);
    }

    @Test
    void idleCanStartARunWithItsOwnDuration() {
        var base = profile(SECOND, REST);
        var settings = new BehaviorProfile(1, SECOND, SECOND, new DurationRange(0.6, 0.6),
                0.15, base.flight(), base.perception(), base.turns(), REST, new Decisions(0, 0, 0, 1, 0));
        var world = world(settings);
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(80, 150, 0);
        world.update(2.25);
        assertEquals(RUNNING, roach.state());
        assertEquals(130, roach.distanceTraveled(), EPSILON);
        world.update(0.35);
        assertEquals(WALKING, roach.state());
        assertEquals(200, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void runBrakesAtContactBeforeTurning() {
        var world = world(profile(SECOND, new Decisions(0, 0, 0, 1, 0)));
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(318, 150, 0);
        world.update(1.30);
        assertEquals(BRAKING, roach.state());
        assertEquals(0.15, roach.brakeDuration());
        assertEquals(0.05, roach.stateTime(), EPSILON);
        assertEquals(0, roach.heading());
        assertEquals(448, roach.x(), EPSILON);
        world.update(0.15);
        assertEquals(TURNING, roach.state());
        assertEquals(0.05, roach.stateTime(), EPSILON);
        assertEquals(448, roach.x(), EPSILON);
        assertEquals(130, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void explicitStopBrakesForConfiguredDurationThenIdles() {
        var base = profile(SECOND, new Decisions(0, 0, 0, 1, 0));
        var settings = new BehaviorProfile(1, SECOND, SECOND, SECOND, 0.4, base.flight(),
                base.perception(), base.turns(), base.walkDecisions(), WALK);
        var world = world(settings);
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(60, 150, 0);
        world.update(1.25);
        roach.stopWalking();
        world.update(0.2);
        assertEquals(BRAKING, roach.state());
        assertEquals(0.4, roach.brakeDuration());
        roach.stopWalking();
        world.update(0.25);
        assertEquals(IDLE, roach.state());
        assertEquals(0.05, roach.stateTime(), EPSILON);
        assertEquals(130, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void wallWinsWhenRunExpiresAtContact() {
        var world = world(profile(SECOND, new Decisions(0, 0, 0, 1, 0)));
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(168, 150, 0);
        world.update(2.15);
        assertEquals(TURNING, roach.state());
        assertEquals(0, roach.stateTime(), EPSILON);
        assertEquals(280, roach.distanceTraveled(), EPSILON);
    }

    @Test
    void mouseContactTriggersOnceUntilTheResetRadiusIsReached() {
        var world = world(profile(SECOND, REST));
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(100, 100, 0);
        world.observeMouse(221, 100);
        assertEquals(MouseProximity.OUTSIDE, roach.mouseProximity());
        // A 72-96-120 triangle exercises the circular detection boundary.
        world.observeMouse(172, 196);
        assertEquals(MouseProximity.ENTERED, roach.mouseProximity());
        world.observeMouse(172, 196);
        assertEquals(MouseProximity.NEAR, roach.mouseProximity());
        world.observeMouse(249, 100);
        assertEquals(MouseProximity.NEAR, roach.mouseProximity());
        world.observeMouse(100, 100);
        assertEquals(MouseProximity.NEAR, roach.mouseProximity());
        world.observeMouse(250, 100);
        assertEquals(MouseProximity.OUTSIDE, roach.mouseProximity());
        world.observeMouse(100, 100);
        assertEquals(MouseProximity.ENTERED, roach.mouseProximity());
    }

    @Test
    void residentsApproachAStationaryMouseIndependentlyWithoutChangingMotion() {
        var world = world(profile(SECOND, REST));
        var first = world.spawnRoach().orElseThrow();
        var second = world.spawnRoach().orElseThrow();
        first.reposition(80, 160, 0);
        second.reposition(380, 160, 180);
        world.observeMouse(240, 160);
        assertEquals(MouseProximity.OUTSIDE, first.mouseProximity());
        assertEquals(MouseProximity.OUTSIDE, second.mouseProximity());
        world.update(0.25);
        world.observeMouse(240, 160);
        assertEquals(MouseProximity.OUTSIDE, first.mouseProximity());
        assertEquals(MouseProximity.ENTERED, second.mouseProximity());
        world.update(0.25);
        world.observeMouse(240, 160);
        assertEquals(MouseProximity.ENTERED, first.mouseProximity());
        assertEquals(MouseProximity.NEAR, second.mouseProximity());
        assertEquals(40, second.distanceTraveled(), EPSILON);
        assertEquals(WALKING, second.state());
        world.clearMouse();
        assertEquals(MouseProximity.OUTSIDE, first.mouseProximity());
        assertEquals(MouseProximity.OUTSIDE, second.mouseProximity());
    }

    @Test
    void offCanvasSamplesEndAnEncounterEvenWhenCloseToAnEdge() {
        var world = world(profile(SECOND, REST));
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(448, 288, 0);
        for (var point : new double[][]{{480, 288}, {448, 320}, {Double.NaN, 288}}) {
            world.observeMouse(479, 319);
            assertEquals(MouseProximity.ENTERED, roach.mouseProximity());
            world.observeMouse(point[0], point[1]);
            assertEquals(MouseProximity.OUTSIDE, roach.mouseProximity());
        }
        roach.reposition(32, 32, 0);
        world.observeMouse(0, 0);
        assertEquals(MouseProximity.ENTERED, roach.mouseProximity());
        world.observeMouse(-1, 0);
        assertEquals(MouseProximity.OUTSIDE, roach.mouseProximity());
    }

    @Test
    void customRadiiApplyOnlyToResidentsWithBehavior() {
        var world = new GameWorld(480, 320);
        var roach = world.spawnRoach().orElseThrow();
        roach.reposition(100, 100, 0);
        world.observeMouse(100, 100);
        assertEquals(MouseProximity.OUTSIDE, roach.mouseProximity());
        var base = profile(SECOND, REST);
        roach.enableBehavior(new BehaviorProfile(1, SECOND, SECOND, SECOND, 0.15, base.flight(),
                new Perception(10, 20, 1, 0.25, 3, SECOND, 30, 0), base.turns(), WALK, WALK), 42);
        world.observeMouse(111, 100);
        assertEquals(MouseProximity.OUTSIDE, roach.mouseProximity());
        world.observeMouse(110, 100);
        assertEquals(MouseProximity.ENTERED, roach.mouseProximity());
        world.observeMouse(120, 100);
        assertEquals(MouseProximity.OUTSIDE, roach.mouseProximity());
    }

    private GameWorld world(BehaviorProfile profile) {
        return new GameWorld(480, 320, new GameWorldConfig(100, 64, Optional.of(profile)), new Random(42));
    }

    private BehaviorProfile profile(DurationRange walk, Decisions decisions) {
        return new BehaviorProfile(1, SECOND, walk, SECOND, 0.15,
                new Flight(true, 260, SECOND, 30),
                new Perception(120, 150, 0, 0.25, 3, SECOND, 30, 0.05),
                List.of(new TurnBand(15, 45, 1)), decisions, WALK);
    }

    /**
     * Visits each ticket once to test exact weights without statistical assertions.
     *
     * @author Simon Tian
     */
    private static final class Tickets implements RandomGenerator {
        private int ticket;

        @Override
        public long nextLong(long bound) {
            assertEquals(100, bound);
            return ticket++;
        }

        @Override
        public long nextLong() {
            throw new AssertionError("Fixed durations must not consume randomness");
        }
    }
}
