package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile;
import com.r7trztrz.roachopia.desktop.animation.AnimationClip;
import com.r7trztrz.roachopia.desktop.animation.AnimationProfile;
import com.r7trztrz.roachopia.desktop.config.BehaviorProfileLoader;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies clip timing without starting JavaFX.
 *
 * @author Simon Tian
 */
class PreviewCycleTest {
    private final AnimationProfile profile = new AnimationProfile(1,
            new AnimationProfile.Idle(3, 0, 0, 0),
            new AnimationProfile.Gait(40, 0, 0, 0, 0, 0, 0),
            new AnimationProfile.Gait(80, 43, 18, 4, 1.2, 4, 38), 0);

    private final BehaviorProfile behavior;

    PreviewCycleTest() throws IOException {
        behavior = BehaviorProfileLoader.loadCommon();
    }

    @Test
    void flightUsesTheMidpointOfTheConfiguredDurationRange() {
        assertEquals(1.75, PreviewCycle.seconds(profile, AnimationClip.FLY, 32, behavior));
        assertEquals(1.75, PreviewCycle.seconds(profile, AnimationClip.FLY, 128, behavior));
    }

    @Test
    void startleUsesBehaviorDurationAtAnySize() {
        assertEquals(0.25, PreviewCycle.seconds(profile, AnimationClip.STARTLE, 32, behavior));
        assertEquals(0.25, PreviewCycle.seconds(profile, AnimationClip.STARTLE, 128, behavior));
    }

    @Test
    void brakeUsesBehaviorDurationAtAnySize() {
        assertEquals(0.15, PreviewCycle.seconds(profile, AnimationClip.BRAKE, 32, behavior));
        assertEquals(0.15, PreviewCycle.seconds(profile, AnimationClip.BRAKE, 128, behavior));
    }

    @Test
    void runUsesItsOwnSpeedAndCycleDistance() {
        assertEquals(0.4, PreviewCycle.seconds(profile, AnimationClip.RUN, 64, behavior));
        assertEquals(0.8, PreviewCycle.seconds(profile, AnimationClip.RUN, 128, behavior));
    }

    @Test
    void idleUsesConfiguredPeriodAtAnySize() {
        assertEquals(3, PreviewCycle.seconds(profile, AnimationClip.IDLE, 32, behavior));
        assertEquals(3, PreviewCycle.seconds(profile, AnimationClip.IDLE, 128, behavior));
    }

    @Test
    void walkScalesDistanceWithBodySizeAtTheReferenceSpeed() {
        assertEquals(0.25, PreviewCycle.seconds(profile, AnimationClip.WALK, 32, behavior));
        assertEquals(0.5, PreviewCycle.seconds(profile, AnimationClip.WALK, 64, behavior));
        assertEquals(1, PreviewCycle.seconds(profile, AnimationClip.WALK, 128, behavior));
    }
}
