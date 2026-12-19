package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.desktop.animation.AnimationClip;
import com.r7trztrz.roachopia.desktop.animation.AnimationProfile;
import org.junit.jupiter.api.Test;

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

    @Test
    void runUsesItsOwnSpeedAndCycleDistance() {
        assertEquals(0.4, PreviewCycle.seconds(profile, AnimationClip.RUN, 64));
        assertEquals(0.8, PreviewCycle.seconds(profile, AnimationClip.RUN, 128));
    }

    @Test
    void idleUsesConfiguredPeriodAtAnySize() {
        assertEquals(3, PreviewCycle.seconds(profile, AnimationClip.IDLE, 32));
        assertEquals(3, PreviewCycle.seconds(profile, AnimationClip.IDLE, 128));
    }

    @Test
    void walkScalesDistanceWithBodySizeAtTheReferenceSpeed() {
        assertEquals(0.25, PreviewCycle.seconds(profile, AnimationClip.WALK, 32));
        assertEquals(0.5, PreviewCycle.seconds(profile, AnimationClip.WALK, 64));
        assertEquals(1, PreviewCycle.seconds(profile, AnimationClip.WALK, 128));
    }
}
