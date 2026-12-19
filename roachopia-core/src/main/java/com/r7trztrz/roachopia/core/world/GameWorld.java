package com.r7trztrz.roachopia.core.world;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.roach.RoachState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Owns a single display's population. All access is confined to the game thread.
 * The world starts empty so opening a window does not implicitly spawn an entity.
 *
 * @author Simon Tian
 */
public final class GameWorld {
    private final List<Roach> residents = new ArrayList<>();
    private final List<Roach> view = Collections.unmodifiableList(residents);
    private final RandomGenerator random;
    private GameWorldConfig config;
    private double width;
    private double height;

    public GameWorld(double width, double height) {
        this(width, height, GameWorldConfig.DEFAULT, RandomGenerator.getDefault());
    }

    public GameWorld(double width, double height, GameWorldConfig config, RandomGenerator random) {
        this.config = Objects.requireNonNull(config, "config");
        this.random = Objects.requireNonNull(random, "random");
        resize(width, height);
    }

    /** A live read-only view. Track entities by UUID across layout changes. */
    public List<Roach> roaches() {
        return view;
    }

    public double width() {
        return width;
    }

    public double height() {
        return height;
    }

    public GameWorldConfig config() {
        return config;
    }

    /** A lower limit blocks new arrivals without evicting existing residents. */
    public void setMaxRoaches(int limit) {
        config = new GameWorldConfig(limit, config.baseSize(), config.behavior());
    }

    public boolean canSpawn() {
        return residents.size() < config.maxRoaches();
    }

    /** Returns empty at capacity without consuming a random placement. */
    public Optional<Roach> spawnRoach() {
        if (!canSpawn()) {
            return Optional.empty();
        }
        var edge = EntryEdge.choose(width, height, random);
        Roach roach = edge.spawn(width, height, radius(RoachAttributes.DEFAULT), random);
        config.behavior().ifPresent(profile -> roach.enableBehavior(profile, random.nextLong()));
        residents.add(roach);
        return Optional.of(roach);
    }

    public boolean removeRoach(UUID id) {
        Objects.requireNonNull(id, "id");
        return residents.removeIf(roach -> roach.id().equals(id));
    }

    /** Advance all residents once in insertion order on the game thread. */
    public void update(double deltaSeconds) {
        if (!Double.isFinite(deltaSeconds) || deltaSeconds < 0) {
            throw new IllegalArgumentException("Time step must be finite and non-negative");
        }
        if (deltaSeconds == 0) {
            return;
        }
        for (Roach roach : residents) {
            roach.update(deltaSeconds, width, height, radius(roach.attributes()), random);
        }
    }

    /** Share one canvas-local sample across residents, including when the mouse is still. */
    public void observeMouse(double x, double y) {
        if (!(x >= 0 && x < width && y >= 0 && y < height)) {
            clearMouse();
            return;
        }
        for (Roach roach : residents) {
            roach.observeMouse(x, y);
        }
    }

    /** A hidden overlay or a pointer outside this display ends all encounters. */
    public void clearMouse() {
        for (Roach roach : residents) {
            roach.clearMouse();
        }
    }

    /** Preserve the entry edge on resize and keep settled centers within the new bounds. */
    public void resize(double newWidth, double newHeight) {
        if (!Double.isFinite(newWidth) || !Double.isFinite(newHeight)
                || newWidth < config.baseSize() || newHeight < config.baseSize()) {
            throw new IllegalArgumentException("World dimensions must fit one ordinary roach");
        }
        if (width == newWidth && height == newHeight) {
            return;
        }
        for (Roach roach : residents) {
            double radius = radius(roach.attributes());
            if (roach.state() == RoachState.ENTERING) {
                EntryEdge.resizeEntry(roach, radius, width, height, newWidth, newHeight);
                continue;
            }
            double x = Math.max(radius, Math.min(roach.x(), newWidth - radius));
            double y = Math.max(radius, Math.min(roach.y(), newHeight - radius));
            roach.reposition(x, y, roach.heading());
        }
        width = newWidth;
        height = newHeight;
    }

    private double radius(RoachAttributes attributes) {
        return config.baseSize() * attributes.sizeScale() / 2;
    }
}
