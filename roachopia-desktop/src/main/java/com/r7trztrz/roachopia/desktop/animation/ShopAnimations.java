package com.r7trztrz.roachopia.desktop.animation;

import java.util.Objects;

/**
 * Validated shop presentation parameters. No duration affects game time or checkout.
 *
 * @author Simon Tian
 */
public record ShopAnimations(int schemaVersion, Window window, Browse browse, Feedback feedback) {
    public ShopAnimations {
        if (schemaVersion != 1) {
            throw new IllegalArgumentException("Unsupported shop animation version");
        }
        Objects.requireNonNull(window);
        Objects.requireNonNull(browse);
        Objects.requireNonNull(feedback);
    }

    /**
     * Scale factors relative to the fitted window.
     *
     * @author Simon Tian
     */
    public record Window(int openMillis, int closeMillis, double openScale, double closeScale) {
        public Window {
            durations(openMillis, closeMillis);
            range(openScale, .5, 1);
            range(closeScale, .5, 1);
        }
    }

    /**
     * Pointer and selection transitions.
     *
     * @author Simon Tian
     */
    public record Browse(int hoverMillis, double hoverScale, double lift, double pressScale, int pressMillis,
                         int tabMillis, int detailMillis) {
        public Browse {
            durations(hoverMillis, pressMillis, tabMillis, detailMillis);
            range(hoverScale, 1, 1.5);
            range(pressScale, .5, 1);
            range(lift, 0, 16);
        }
    }

    /**
     * A shared feedback profile for every product level.
     *
     * @author Simon Tian
     */
    public record Feedback(int purchaseMillis, int equipMillis, double purchaseScale, double equipScale,
                           double badgeScale, int unlockMillis, double shakeDegrees, int noticeMillis,
                           int deltaMillis, double rise) {
        public Feedback {
            durations(purchaseMillis, equipMillis, unlockMillis, noticeMillis, deltaMillis);
            range(purchaseScale, 1, 1.5);
            range(equipScale, 1, 1.5);
            range(badgeScale, 1, 1.5);
            range(shakeDegrees, 0, 45);
            range(rise, 0, 48);
        }
    }

    private static void durations(int... values) {
        for (int millis : values) {
            range(millis, 1, 10000);
        }
    }

    private static void range(double value, double min, double max) {
        if (!(value >= min && value <= max)) {
            throw new IllegalArgumentException("Invalid shop animation parameter: " + value);
        }
    }
}
