package com.r7trztrz.roachopia.tools.preview;

/**
 * Tracks a continuous clip position with manual stepping on a 60 Hz reference grid.
 * The right endpoint is available for inspecting the loop seam.
 *
 * @author Simon Tian
 */
final class Playback {
    private static final int FPS = 60;
    private double duration = 1;
    private double seconds;
    private double speed = 1;
    private boolean playing;
    private boolean looping = true;

    void setDuration(double duration) {
        if (!Double.isFinite(duration) || duration <= 0) {
            throw new IllegalArgumentException("Expected a positive finite duration");
        }
        seconds = progress() * duration;
        this.duration = duration;
    }

    void setSpeed(double speed) {
        if (!Double.isFinite(speed) || speed <= 0) {
            throw new IllegalArgumentException("Expected a positive finite speed");
        }
        this.speed = speed;
    }

    void setLooping(boolean looping) {
        this.looping = looping;
    }

    boolean playing() {
        return playing;
    }

    double progress() {
        return seconds / duration;
    }

    double seconds() {
        return seconds;
    }

    void play() {
        if (seconds >= duration) {
            seconds = 0;
        }
        playing = true;
    }

    void pause() {
        playing = false;
    }

    void seek(double progress) {
        if (!Double.isFinite(progress)) {
            throw new IllegalArgumentException("Expected finite progress");
        }
        seconds = Math.max(0, Math.min(1, progress)) * duration;
    }

    void advance(double delta) {
        if (!playing || delta <= 0 || !Double.isFinite(delta)) {
            return;
        }
        seconds += delta * speed;
        if (seconds >= duration) {
            if (looping) {
                seconds %= duration;
            } else {
                seconds = duration;
                pause();
            }
        }
    }

    void step(boolean forward) {
        pause();
        // Snap to the adjacent sample even after a seek between frames.
        double frame = seconds * FPS;
        double next = forward ? Math.floor(frame + 1e-9) + 1 : Math.ceil(frame - 1e-9) - 1;
        if (looping && next < 0) {
            next = Math.ceil(duration * FPS) - 1;
        }
        if (looping && next / FPS >= duration) {
            next = 0;
        }
        seconds = Math.max(0, Math.min(duration, next / FPS));
    }
}
