package com.r7trztrz.roachopia.core.world;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile;

import java.util.Objects;
import java.util.Optional;

/**
 * Spawn limit and unscaled body diameter in logical pixels.
 *
 * @author Simon Tian
 */
public record GameWorldConfig(int maxRoaches, double baseSize, Optional<BehaviorProfile> behavior) {
    public static final GameWorldConfig DEFAULT = new GameWorldConfig(100, 64);

    /** Simulation-only worlds can run without autonomous decisions. */
    public GameWorldConfig(int maxRoaches, double baseSize) {
        this(maxRoaches, baseSize, Optional.empty());
    }

    public GameWorldConfig {
        Objects.requireNonNull(behavior, "behavior");
        if (maxRoaches < 0) {
            throw new IllegalArgumentException("The spawn limit cannot be negative");
        }
        if (!Double.isFinite(baseSize) || baseSize <= 0) {
            throw new IllegalArgumentException("The base size must be finite and positive");
        }
    }
}
