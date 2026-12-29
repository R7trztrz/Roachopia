package com.r7trztrz.roachopia.core.interaction;

/**
 * Limits waiting individuals separately from the world's living population.
 * The paced rate is retained while instant delivery is selected.
 *
 * @author Simon Tian
 */
public record SpawnPolicy(long capacity, long perSecond, boolean instant, int maxRoaches) {
    public static final int MAX_ROACHES = 500;
    public static final int MAX_CAPACITY = 100_000;
    public static final int MAX_RATE = 100;
    public static final SpawnPolicy DEFAULT = new SpawnPolicy(1_000, 10, false, 100);

    public SpawnPolicy {
        if (capacity < 1 || capacity > MAX_CAPACITY || perSecond < 1 || perSecond > MAX_RATE
                || maxRoaches < 1 || maxRoaches > MAX_ROACHES) {
            throw new IllegalArgumentException("Spawn preferences outside supported limits");
        }
    }
}
