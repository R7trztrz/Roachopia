package com.r7trztrz.roachopia.desktop.loop;

import javafx.animation.AnimationTimer;

import java.util.Objects;
import java.util.function.DoubleConsumer;

/**
 * Delivers paced frames on the JavaFX application thread. The callback receives
 * elapsed simulation seconds, or zero for the initial frame after each start.
 *
 * @author Simon Tian
 */
public final class GameLoop extends AnimationTimer {
    private final FrameClock clock = new FrameClock();
    private final DoubleConsumer onFrame;
    private boolean running;

    public GameLoop(DoubleConsumer onFrame) {
        this.onFrame = Objects.requireNonNull(onFrame, "onFrame");
    }

    /** Change the pacing limit without discarding time since the last delivered frame. */
    public void setFrameRate(int fps) {
        clock.setFrameRate(fps);
    }

    @Override
    public void start() {
        if (!running) {
            clock.reset();
            super.start();
            running = true;
        }
    }

    @Override
    public void stop() {
        if (running) {
            super.stop();
            running = false;
        }
    }

    @Override
    public void handle(long now) {
        if (running) {
            clock.tick(now).ifPresent(onFrame);
        }
    }
}
