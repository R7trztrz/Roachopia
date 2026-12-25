package com.r7trztrz.roachopia.core.entity;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * A movable dust canister whose contents and sale value are fixed at ejection.
 *
 * @author Simon Tian
 */
public final class DustCanister implements WorldEntity {
    public static final int CAPACITY = 20;

    private final UUID id;
    private final double ejectedAt;
    private final List<Corpse> contents;
    private final long totalSaleValue;
    private double x;
    private double y;

    /** Both automatic and early ejection seal an independent snapshot of the vacuum load. */
    public static DustCanister eject(double x, double y, List<Corpse> contents) {
        return new DustCanister(UUID.randomUUID(), x, y, contents);
    }

    public static DustCanister eject(double x, double y, List<Corpse> contents, double gameTime) {
        if (!Double.isFinite(gameTime) || gameTime < 0) {
            throw new IllegalArgumentException("Invalid canister ejection time");
        }
        return new DustCanister(UUID.randomUUID(), x, y, contents, gameTime);
    }

    /** Restored or pre-placed canisters have no active launch. */
    public DustCanister(UUID id, double x, double y, List<Corpse> contents) {
        this(id, x, y, contents, Double.NEGATIVE_INFINITY);
    }

    private DustCanister(UUID id, double x, double y, List<Corpse> contents, double ejectedAt) {
        this.ejectedAt = ejectedAt;
        this.id = Objects.requireNonNull(id, "id");
        reposition(x, y);
        this.contents = List.copyOf(contents);
        if (this.contents.isEmpty() || this.contents.size() > CAPACITY) {
            throw new IllegalArgumentException("A canister must contain between 1 and " + CAPACITY + " corpses");
        }

        // Distinct snapshots of the same roach must never contribute twice.
        Set<UUID> ids = new HashSet<>();
        long total = 0;
        for (Corpse corpse : this.contents) {
            if (!ids.add(corpse.id())) {
                throw new IllegalArgumentException("Duplicate corpse ID: " + corpse.id());
            }
            total = Math.addExact(total, corpse.saleValue());
        }
        this.totalSaleValue = total;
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

    /** Updates the canister position during ejection, dragging or a layout change. */
    public void reposition(double x, double y) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException("Position must be finite");
        }
        this.x = x;
        this.y = y;
    }

    public double ageSeconds(double gameTime) {
        return Math.max(0, gameTime - ejectedAt);
    }

    public List<Corpse> contents() {
        return contents;
    }

    public int count() {
        return contents.size();
    }

    public long totalSaleValue() {
        return totalSaleValue;
    }
}
