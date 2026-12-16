package com.r7trztrz.roachopia.tools.preview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises playback independently of JavaFX pulse timing.
 *
 * @author Simon Tian
 */
class PlaybackTest {
    private final Playback playback = new Playback();

    @Test
    void appliesSpeedOnlyWhilePlayingAndKeepsLoopRemainder() {
        playback.setDuration(0.7);
        playback.setSpeed(4);
        playback.play();
        playback.advance(0.4);
        assertEquals(0.2, playback.seconds(), 1e-10);
        playback.pause();
        playback.advance(0.1);
        assertEquals(0.2, playback.seconds(), 1e-10);
    }

    @Test
    void stopsAtEndAndReplaysFromStart() {
        playback.setLooping(false);
        playback.play();
        playback.advance(1.5);
        assertFalse(playback.playing());
        assertEquals(1, playback.progress());
        playback.play();
        assertEquals(0, playback.progress());
    }

    @Test
    void resizePreservesPhaseAndSeekingClamps() {
        playback.seek(0.25);
        playback.setDuration(2.6);
        assertEquals(0.65, playback.seconds());
        playback.seek(3);
        assertEquals(1, playback.progress());
        playback.seek(-1);
        assertEquals(0, playback.progress());
    }

    @Test
    void stepsExactlyOneCycleAtReferenceRateRegardlessOfSpeed() {
        playback.setDuration(2.6);
        playback.setSpeed(0.1);
        playback.play();
        playback.step(false);
        assertFalse(playback.playing());
        assertEquals(155 / 60.0, playback.seconds());
        playback.step(true);
        assertEquals(0, playback.seconds());
        playback.setDuration(0.7);
        for (int i = 0; i < 42; i++) {
            playback.step(true);
        }
        assertEquals(0, playback.seconds());
    }

    @Test
    void handlesPartialFinalFrameAndNonLoopingBounds() {
        playback.setDuration(0.175);
        playback.step(false);
        assertEquals(10 / 60.0, playback.seconds());
        playback.setLooping(false);
        playback.step(true);
        assertEquals(1, playback.progress());
        playback.seek(0);
        playback.step(false);
        assertEquals(0, playback.progress());
    }
}
