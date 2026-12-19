package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.animation.AnimationClip;
import com.r7trztrz.roachopia.desktop.animation.AnimationProfile;

/**
 * Computes reference timing at default movement speeds, independently of camera zoom.
 *
 * @author Simon Tian
 */
final class PreviewCycle {
    private PreviewCycle() {
    }

    static double seconds(AnimationProfile profile, AnimationClip clip, double size, BehaviorProfile behavior) {
        return seconds(profile, clip, size, 90, RoachAttributes.DEFAULT.turnSpeed(), behavior);
    }

    static double seconds(AnimationProfile profile, AnimationClip clip, double size,
                          double degrees, double degreesPerSecond, BehaviorProfile behavior) {
        return switch (clip) {
            case FLY -> {
                var range = behavior.flight().duration();
                yield (range.minDuration() + range.maxDuration()) / 2;
            }
            case STARTLE -> behavior.perception().startleDuration();
            case BRAKE -> behavior.brakeDuration();
            case TURN -> Math.abs(degrees) / degreesPerSecond;
            case IDLE -> profile.idle().period();
            case RUN -> profile.run().cycleDistance() * (size / GameWorldConfig.DEFAULT.baseSize())
                    / RoachAttributes.DEFAULT.runSpeed();
            case WALK -> profile.walk().cycleDistance() * (size / GameWorldConfig.DEFAULT.baseSize())
                    / RoachAttributes.DEFAULT.walkSpeed();
        };
    }
}
