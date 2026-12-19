package com.r7trztrz.roachopia.desktop.animation;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.roach.RoachState;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static com.r7trztrz.roachopia.core.roach.RoachState.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks animation sampling without a JavaFX toolkit or real-time waits.
 *
 * @author Simon Tian
 */
class RoachAnimatorTest {
    private static final double EPSILON = 1e-9;
    private static final UUID ZERO = new UUID(0, 0);
    private final RoachAnimator animator = new RoachAnimator(new AnimationProfile(1,
            new AnimationProfile.Idle(2.6, 0.016, 1.8, 9),
            new AnimationProfile.Gait(56, 28, 12, 2.6, 1.2, 6, 0),
            new AnimationProfile.Gait(72, 43, 18, 4, 1.2, 4, 38), 0.12));

    @Test
    void entryAndWalkingSelectOneVisualClip() {
        assertEquals(AnimationClip.TURN, RoachAnimator.clipFor(TURNING));
        assertEquals(AnimationClip.IDLE, RoachAnimator.clipFor(IDLE));
        assertEquals(AnimationClip.WALK, RoachAnimator.clipFor(ENTERING));
        assertEquals(AnimationClip.WALK, RoachAnimator.clipFor(WALKING));
    }

    @Test
    void idleUsesElapsedSecondsAndLeavesLegsStill() {
        var roach = create(ZERO, IDLE, 80, 1);
        advance(roach, 0.65);
        var pose = animator.sample(roach);
        assertEquals(1.016, pose.bodyScale(), EPSILON);
        assertEquals(1.8, pose.headRotation(), EPSILON);
        assertEquals(0, pose.legLift(0));
        assertEquals(0, pose.legReach(0));
        assertEquals(0, roach.distanceTraveled());
        assertEquals(pose, animator.sample(roach));
    }

    @Test
    void speedAndScaleChangeTheTimeToCoverAQuarterStride() {
        var ordinary = create(ZERO, WALKING, 80, 1);
        var fast = create(ZERO, WALKING, 160, 1);
        var giant = create(ZERO, WALKING, 80, 2);
        advance(ordinary, 0.175);
        advance(fast, 0.0875);
        advance(giant, 0.35);
        var expected = animator.sampleCycle(AnimationClip.WALK, 0.25);
        assertEquals(expected, animator.sample(ordinary));
        assertEquals(expected, animator.sample(fast));
        assertEquals(expected, animator.sample(giant));
    }

    @Test
    void entryAndWalkingShareTheSameDistanceClock() {
        var roach = new Roach(ZERO, RoachAttributes.DEFAULT, RoachAppearance.DEFAULT,
                -32, 100, 0, ENTERING);
        advance(roach, 0.7);
        assertEquals(ENTERING, roach.state());
        assertEquals(animator.sampleCycle(AnimationClip.WALK, 0), animator.sample(roach));
        advance(roach, 0.1);
        assertEquals(WALKING, roach.state());
        assertEquals(0, roach.stateTime(), EPSILON);
        assertEquals(animator.sampleCycle(AnimationClip.WALK, 8.0 / 56), animator.sample(roach));
    }

    @Test
    void alternatingTripodsAreHalfACycleApart() {
        var start = animator.sampleCycle(AnimationClip.WALK, 0);
        assertEquals(28, start.legReach(0));
        assertEquals(-28, start.legReach(1));
        var first = animator.sampleCycle(AnimationClip.WALK, 0.25);
        var second = animator.sampleCycle(AnimationClip.WALK, 0.75);
        assertEquals(12, first.legLift(0), EPSILON);
        assertEquals(0, first.legLift(1));
        assertEquals(0, second.legLift(0));
        assertEquals(12, second.legLift(1), EPSILON);
    }

    @Test
    void individualOffsetsAreStableAndIndependentOfSampleOrder() {
        UUID id = UUID.fromString("c92df63b-bb44-45d2-871e-924248ed17ce");
        var first = create(id, WALKING, 80, 1);
        var other = create(new UUID(1, 2), WALKING, 80, 1);
        var pose = animator.sample(first);
        assertNotEquals(pose, animator.sample(other));
        assertEquals(pose, animator.sample(create(id, WALKING, 80, 1)));
        assertEquals(pose, animator.sample(first));
        assertEquals(0, first.stateTime());
        assertEquals(0, first.distanceTraveled());
    }

    @Test
    void previewWrapsCyclesInBothDirections() {
        assertEquals(animator.sampleCycle(AnimationClip.IDLE, 0),
                animator.sampleCycle(AnimationClip.IDLE, 1));
        assertEquals(animator.sampleCycle(AnimationClip.WALK, -0.25),
                animator.sampleCycle(AnimationClip.WALK, 2.75));
        assertThrows(IllegalArgumentException.class, () -> animator.sampleCycle(AnimationClip.IDLE, Double.NaN));
    }

    @Test
    void turnFootworkAlternatesAndHeadLeansIntoTheTurn() {
        var right = animator.sampleTurn(90, 0.25);
        var left = animator.sampleTurn(-90, 0.25);
        assertTrue(right.legLift(0) > 0);
        assertTrue(animator.sampleTurn(90, 0.75).legLift(1) > 0);
        assertTrue(right.headRotation() > 0);
        assertEquals(-right.headRotation(), left.headRotation(), EPSILON);
        assertEquals(RoachPose.REST, animator.sampleTurn(90, 0));
        assertEquals(RoachPose.REST, animator.sampleTurn(90, 1));
    }

    @Test
    void runningUsesActualDistanceScaledByBodySize() {
        var runner = create(ZERO, RUNNING, 80, 1);
        var large = create(ZERO, RUNNING, 80, 2);
        advance(runner, 0.09);
        advance(large, 0.18);
        assertEquals(AnimationClip.RUN, RoachAnimator.clipFor(RUNNING));
        var pose = animator.sample(runner);
        assertEquals(18, runner.distanceTraveled(), EPSILON);
        assertEquals(pose, animator.sample(large));
        assertEquals(18, pose.legLift(0), EPSILON);
        assertEquals(4, pose.bodyRotation(), EPSILON);
        assertEquals(38, pose.antennaSweep());
        assertEquals(43, animator.sampleCycle(AnimationClip.RUN, 0).reach());
        assertEquals(19, RoachPose.REST.blendTo(pose, 0.5).antennaSweep());
    }

    private Roach create(UUID id, RoachState state, double speed, double scale) {
        return new Roach(id, new RoachAttributes(speed, 200, 360, scale),
                RoachAppearance.DEFAULT, 100, 100, 0, state);
    }

    private void advance(Roach roach, double seconds) {
        roach.update(seconds, 1000, 800, 32 * roach.attributes().sizeScale(), new Random(42));
    }
}
