package com.r7trztrz.roachopia.core.world;

/**
 * Spawn limit and unscaled body diameter in logical pixels.
 *
 * @author Simon Tian
 */
public record GameWorldConfig(int maxRoaches, double baseSize) {
    public static final GameWorldConfig DEFAULT = new GameWorldConfig(500, 64);

    public GameWorldConfig {
        if (maxRoaches < 0) {
            throw new IllegalArgumentException("The spawn limit cannot be negative");
        }
        if (!Double.isFinite(baseSize) || baseSize <= 0) {
            throw new IllegalArgumentException("The base size must be finite and positive");
        }
    }
}
