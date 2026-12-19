package com.r7trztrz.roachopia.desktop.animation;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.roach.RoachState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies per-resident transitions using simulation time and deterministic motion.
 *
 * @author Simon Tian
 */
class WorldAnimatorTest {
    private final AnimationProfile profile = new AnimationProfile(1,
            new AnimationProfile.Idle(2.6, 0.016, 1.8, 9),
            new AnimationProfile.Gait(56, 28, 12, 2.6, 1.2, 6, 0),
            new AnimationProfile.Gait(72, 43, 18, 4, 1.2, 4, 38), 0.12);
    private final WorldAnimator world = new WorldAnimator(profile);
    private final RoachAnimator sampler = new RoachAnimator(profile);
    private final Roach roach = new Roach(new UUID(0, 0), RoachAttributes.DEFAULT,
            RoachAppearance.DEFAULT, 100, 100, 0, RoachState.WALKING);

    @Test
    void firstFrameEntryAndWallContactKeepTheDistanceClock() {
        var entering = Roach.entering(-32, 100, 0);
        assertEquals(sampler.sample(entering), frame(entering));
        advance(entering, 0.8);
        assertEquals(RoachState.WALKING, entering.state());
        assertEquals(sampler.sample(entering), frame(entering));
        entering.reposition(967, 100, 0);
        advance(entering, 0.025);
        assertNotEquals(0, entering.heading());
        assertEquals(sampler.sample(entering), frame(entering));
    }

    @Test
    void stoppingEasesIntoTheMovingIdlePoseWithoutAdvancingOnRedraw() {
        RoachPose start = frame(roach);
        roach.stopWalking();
        assertEquals(start, frame(roach));
        advance(roach, 0.03);
        assertEquals(28 * (1 - 0.15625), frame(roach).reach(), 1e-9);
        advance(roach, 0.03);
        RoachPose halfway = frame(roach);
        assertEquals(14, halfway.reach(), 1e-9);
        assertEquals((1 + sampler.sample(roach).bodyScale()) / 2, halfway.bodyScale(), 1e-9);
        assertEquals(halfway, frame(roach));
        advance(roach, 0.06);
        assertEquals(sampler.sample(roach), frame(roach));
        assertEquals(0, roach.distanceTraveled());
    }

    @Test
    void restartingMidTransitionBlendsFromTheLastVisiblePose() {
        frame(roach);
        roach.stopWalking();
        advance(roach, 0.05);
        RoachPose partial = frame(roach);
        roach.startWalking();
        assertEquals(partial, frame(roach));
        advance(roach, 0.12);
        assertEquals(sampler.sample(roach), frame(roach));
    }

    @Test
    void zeroDurationCutsImmediately() {
        var cuts = new WorldAnimator(new AnimationProfile(1, profile.idle(), profile.walk(), profile.run(), 0));
        cuts.forEachPose(List.of(roach), (resident, pose) -> assertEquals(sampler.sample(resident), pose));
        roach.stopWalking();
        cuts.forEachPose(List.of(roach), (resident, pose) -> assertEquals(sampler.sample(resident), pose));
    }

    @Test
    void historyFollowsIdentityAndExpiresAfterSameSizeReplacement() {
        Roach other = Roach.entering(-32, 100, 0);
        RoachPose first = frame(roach);
        roach.stopWalking();
        var poses = new ArrayList<RoachPose>();
        world.forEachPose(List.of(other, roach), (resident, pose) -> poses.add(pose));
        assertEquals(List.of(sampler.sample(other), first), poses);
        world.forEachPose(List.of(other, Roach.entering(-32, 120, 0)), (resident, pose) -> {});
        assertEquals(sampler.sample(roach), frame(roach));
        world.forEachPose(List.of(), (resident, pose) -> fail("Empty worlds have no poses"));
        roach.startWalking();
        assertEquals(sampler.sample(roach), frame(roach));
    }

    private RoachPose frame(Roach resident) {
        var poses = new ArrayList<RoachPose>();
        world.forEachPose(List.of(resident), (entity, pose) -> poses.add(pose));
        assertEquals(1, poses.size());
        return poses.get(0);
    }

    private void advance(Roach resident, double seconds) {
        resident.update(seconds, 1000, 800, 32, new Random(42));
    }
}
