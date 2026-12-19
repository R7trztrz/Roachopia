package com.r7trztrz.roachopia.desktop.animation;

import com.r7trztrz.roachopia.core.roach.Roach;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Samples one world's residents in draw order and blends changes of visual clip.
 * Animation time comes exclusively from the simulation, including after a pause.
 *
 * @author Simon Tian
 */
public final class WorldAnimator {
    private final RoachAnimator animator;
    private final double duration;
    private final Map<UUID, Track> tracks = new HashMap<>();
    private long frame;

    public WorldAnimator(AnimationProfile profile) {
        animator = new RoachAnimator(profile);
        duration = profile.transitionDuration();
    }

    /** Supply the complete population, with one stable UUID per resident. */
    public void forEachPose(List<Roach> residents, BiConsumer<Roach, RoachPose> draw) {
        frame++;
        for (Roach roach : residents) {
            Track track = tracks.computeIfAbsent(roach.id(), ignored -> new Track());
            track.lastFrame = frame;
            draw.accept(roach, track.sample(roach, animator, duration));
        }
        // New arrivals are registered before comparing counts, even on same-size replacements.
        if (tracks.size() > residents.size()) {
            tracks.values().removeIf(track -> track.lastFrame != frame);
        }
    }

    /**
     * Keeps the last visible pose so a new transition can interrupt an unfinished one.
     *
     * @author Simon Tian
     */
    private static final class Track {
        private long lastFrame;
        private AnimationClip clip;
        private RoachPose source;
        private RoachPose visible;

        private RoachPose sample(Roach roach, RoachAnimator animator, double duration) {
            AnimationClip next = RoachAnimator.clipFor(roach.state());
            if (clip != next) {
                source = visible;
                clip = next;
            }
            RoachPose target = animator.sample(roach);
            // Keep the first compression visible even for very short clips.
            double blend = switch (next) {
                case FLY -> Math.min(duration, roach.flightDuration() / 8);
                case TURN -> Math.min(duration, Math.abs(roach.turnAngle()) / roach.attributes().turnSpeed() / 3);
                case STARTLE -> Math.min(duration, roach.startleDuration() / 5);
                case BRAKE -> Math.min(duration, roach.brakeDuration() / 5);
                default -> duration;
            };
            if (source == null || roach.stateTime() >= blend) {
                source = null;
                visible = target;
            } else {
                // Smoothstep eases in and out while the target clip keeps advancing.
                double t = roach.stateTime() / blend;
                visible = source.blendTo(target, t * t * (3 - 2 * t));
            }
            return visible;
        }
    }
}
