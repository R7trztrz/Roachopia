package com.r7trztrz.roachopia.core.entity;

import java.util.Objects;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * A persistent splatter with its own identity and cleaning progress.
 * Its position, shape and clockwise rotation in degrees remain fixed after creation.
 *
 * @author Simon Tian
 */
public final class Stain implements WorldEntity {
    public static final double DEFAULT_SIZE = 128.0;
    public static final int DEFAULT_DURABILITY = 5;

    /**
     * Logical silhouettes for the renderer to map to individual assets.
     *
     * @author Simon Tian
     */
    public enum Shape {
        ROUND, OVAL, STARBURST, SCATTERED, DRIPPING
    }

    private static final Shape[] SHAPES = Shape.values();

    private final UUID id;
    private final double x;
    private final double y;
    private final Shape shape;
    private final double rotation;
    private final double createdAtSeconds;
    private final double size;
    private final int maxDurability;
    private int durability;

    /** Creates a full-strength stain, allowing variants to specify their size and durability. */
    public Stain(UUID id, double x, double y, Shape shape, double rotation, double size, int maxDurability) {
        this(id, x, y, shape, rotation, size, maxDurability, 0);
    }

    private Stain(UUID id, double x, double y, Shape shape, double rotation, double size,
                  int maxDurability, double createdAtSeconds) {
        this.createdAtSeconds = createdAtSeconds;
        this.id = Objects.requireNonNull(id, "id");
        this.shape = Objects.requireNonNull(shape, "shape");
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException("Position must be finite");
        }
        if (!(rotation >= 0 && rotation < 360)) {
            throw new IllegalArgumentException("Rotation must be in [0, 360)");
        }
        if (!Double.isFinite(size) || size <= 0 || maxDurability <= 0) {
            throw new IllegalArgumentException("Size and durability must be positive and finite");
        }
        this.x = x;
        this.y = y;
        this.rotation = rotation;
        this.size = size;
        this.maxDurability = maxDurability;
        this.durability = maxDurability;
    }

    /** Uses the resolved splatter outcome without rolling the weapon probability again. */
    public static Stain from(Corpse corpse, RandomGenerator random) {
        Objects.requireNonNull(corpse, "corpse");
        Objects.requireNonNull(random, "random");
        if (!corpse.splattered()) {
            throw new IllegalArgumentException("A non-splattering kill cannot create a stain");
        }
        return new Stain(UUID.randomUUID(), corpse.x(), corpse.y(), SHAPES[random.nextInt(SHAPES.length)],
                random.nextDouble(360.0), DEFAULT_SIZE, DEFAULT_DURABILITY, corpse.deathTimeSeconds());
    }

    @Override
    public UUID id() {
        return id;
    }

    @Override
    public double x() {
        return x;
    }

    @Override
    public double y() {
        return y;
    }

    public Shape shape() {
        return shape;
    }

    public double rotation() {
        return rotation;
    }

    /** Independent of the corpse, which may later be collected. */
    public double createdAtSeconds() {
        return createdAtSeconds;
    }

    public double size() {
        return size;
    }

    public int maxDurability() {
        return maxDurability;
    }

    public int durability() {
        return durability;
    }

    public boolean isClean() {
        return durability == 0;
    }

    /** Returns true only for the application that finishes cleaning this stain. */
    public boolean clean(int power) {
        if (power <= 0) {
            throw new IllegalArgumentException("Cleaning power must be positive");
        }
        if (isClean()) {
            return false;
        }
        durability = Math.max(0, durability - power);
        return isClean();
    }

    /** Keep unfinished stains visible until the final cleaning action removes them. */
    public double opacity() {
        return isClean() ? 0.0 : 0.25 + 0.75 * durability / maxDurability;
    }
}
