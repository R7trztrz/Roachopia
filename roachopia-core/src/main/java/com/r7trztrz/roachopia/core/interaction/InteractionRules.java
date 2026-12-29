package com.r7trztrz.roachopia.core.interaction;

/**
 * Independent positive thresholds. One gold seed is one thousandth of a yuan.
 *
 * @author Simon Tian
 */
public record InteractionRules(long danmakuPerRoach, long goldSeedsPerRoach) {
    public static final InteractionRules DEFAULT = new InteractionRules(1, 1);

    public InteractionRules {
        if (danmakuPerRoach <= 0 || goldSeedsPerRoach <= 0) {
            throw new IllegalArgumentException("Interaction thresholds must be positive");
        }
    }
}
