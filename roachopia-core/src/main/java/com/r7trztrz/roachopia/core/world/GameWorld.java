package com.r7trztrz.roachopia.core.world;

import com.r7trztrz.roachopia.core.economy.CorpsePricing;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.entity.DustCanister;
import com.r7trztrz.roachopia.core.entity.Stain;
import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;
import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.roach.RoachState;
import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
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
    private final List<Corpse> corpses = new ArrayList<>();
    private final List<Stain> stains = new ArrayList<>();
    private final List<DustCanister> canisters = new ArrayList<>();
    private final List<Corpse> corpseView = Collections.unmodifiableList(corpses);
    private final List<Stain> stainView = Collections.unmodifiableList(stains);
    private final List<DustCanister> canisterView = Collections.unmodifiableList(canisters);
    private final RandomGenerator random;
    private final CorpsePricing pricing;
    private double gameTimeSeconds;
    private double timeCompensation;
    private GameWorldConfig config;
    private double width;
    private double height;

    public GameWorld(double width, double height) {
        this(width, height, GameWorldConfig.DEFAULT, RandomGenerator.getDefault());
    }

    public GameWorld(double width, double height, GameWorldConfig config, RandomGenerator random) {
        this(width, height, config, random, CorpsePricing.STANDARD);
    }

    public GameWorld(double width, double height, GameWorldConfig config, RandomGenerator random,
                     CorpsePricing pricing) {
        this.pricing = Objects.requireNonNull(pricing, "pricing");
        this.config = Objects.requireNonNull(config, "config");
        this.random = Objects.requireNonNull(random, "random");
        resize(width, height);
    }

    /** A live read-only view. Track entities by UUID across layout changes. */
    public List<Roach> roaches() {
        return view;
    }

    /** Ground entities retain insertion order so the last item draws on top. */
    public List<Corpse> corpses() {
        return corpseView;
    }

    /** Install a variant stain without re-rolling its shape or durability. */
    public void addStain(Stain stain) {
        Objects.requireNonNull(stain);
        if (stain.isClean() || stains.stream().anyMatch(existing -> existing.id().equals(stain.id()))) {
            throw new IllegalArgumentException("Expected an active, unique stain");
        }
        stains.add(stain);
    }

    public List<Stain> stains() {
        return stainView;
    }

    public List<DustCanister> canisters() {
        return canisterView;
    }

    public double gameTimeSeconds() {
        return gameTimeSeconds;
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
        return spawnRoach(SpawnOrigin.MANUAL);
    }

    public Optional<Roach> spawnRoach(SpawnOrigin origin) {
        Objects.requireNonNull(origin, "origin");
        if (!canSpawn()) {
            return Optional.empty();
        }
        var edge = EntryEdge.choose(width, height, random);
        Roach roach = edge.spawn(width, height, radius(RoachAttributes.DEFAULT), random, origin);
        config.behavior().ifPresent(profile -> roach.enableBehavior(profile, random.nextLong()));
        residents.add(roach);
        return Optional.of(roach);
    }

    /** Despawns a resident without producing a kill or any ground entities. */
    public boolean removeRoach(UUID id) {
        Objects.requireNonNull(id, "id");
        return residents.removeIf(roach -> roach.id().equals(id));
    }

    /** Applies a resolved hit once. Validate both outcomes before changing any collection. */
    public Optional<DeathResult> killRoach(UUID id, ToolId tool, boolean splattered) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tool, "tool").requireCombat();
        for (int i = 0; i < residents.size(); i++) {
            Roach roach = residents.get(i);
            if (roach.id().equals(id)) {
                Corpse corpse = Corpse.from(roach, tool, splattered, gameTimeSeconds, pricing.evaluate(roach));
                Optional<Stain> stain = splattered ? Optional.of(Stain.from(corpse, random)) : Optional.empty();
                residents.remove(i);
                corpses.add(corpse);
                stain.ifPresent(stains::add);
                return Optional.of(new DeathResult(corpse, stain));
            }
        }
        return Optional.empty();
    }

    /**
     * Tests the death delay against the simulation clock. Frame accumulation and deadline
     * addition can round one representable value apart, just as for tool cooldowns.
     */
    public boolean isCollectible(Corpse corpse) {
        return corpse.isCollectible(Math.nextUp(gameTimeSeconds));
    }

    /** Transfers a fully settled corpse to its caller, leaving any stain in place. */
    public Optional<Corpse> collectCorpse(UUID id) {
        Objects.requireNonNull(id, "id");
        for (int i = corpses.size() - 1; i >= 0; i--) {
            Corpse corpse = corpses.get(i);
            if (corpse.id().equals(id) && isCollectible(corpse)) {
                return Optional.of(corpses.remove(i));
            }
        }
        return Optional.empty();
    }

    /** Applies one effective stroke to all matching stains and returns the number removed. */
    public int cleanStains(Predicate<Stain> affected, int power) {
        Objects.requireNonNull(affected, "affected");
        if (power <= 0) {
            throw new IllegalArgumentException("Cleaning power must be positive");
        }
        return cleanStains(stain -> affected.test(stain) ? power : 0);
    }

    /** Apply independent damage amounts without modifying the collection during traversal. */
    public int cleanStains(ToIntFunction<Stain> damage) {
        int before = stains.size();
        stains.removeIf(stain -> {
            if (stain.isClean()) {
                return true;
            }
            int amount = damage.applyAsInt(stain);
            return amount > 0 && stain.clean(amount);
        });
        return before - stains.size();
    }

    /** Returns a previously collected corpse to the top of the ground draw order. */
    public void dropCorpse(Corpse corpse, double x, double y) {
        Objects.requireNonNull(corpse, "corpse");
        if (!isCollectible(corpse)) {
            throw new IllegalArgumentException("Cannot drop a corpse before its death animation ends");
        }
        requireDetached(Set.of(corpse.id()));
        corpses.add(corpse.at(x, y));
    }

    /** Accepts a sealed load from a vacuum, including one restored from a previous session. */
    public void addCanister(DustCanister canister) {
        Objects.requireNonNull(canister, "canister");
        if (canisters.stream().anyMatch(existing -> existing.id().equals(canister.id()))) {
            throw new IllegalArgumentException("Duplicate canister ID");
        }
        var ids = new HashSet<UUID>();
        for (Corpse corpse : canister.contents()) {
            ids.add(corpse.id());
        }
        requireDetached(ids);
        canisters.add(canister);
    }

    private void requireDetached(Set<UUID> ids) {
        if (residents.stream().anyMatch(roach -> ids.contains(roach.id()))
                || corpses.stream().anyMatch(corpse -> ids.contains(corpse.id()))) {
            throw new IllegalArgumentException("The world already owns this individual");
        }
        for (DustCanister existing : canisters) {
            if (existing.contents().stream().anyMatch(corpse -> ids.contains(corpse.id()))) {
                throw new IllegalArgumentException("Corpse already sealed in a canister");
            }
        }
    }

    /** Removes the entire sealed load in a single transfer. */
    public Optional<DustCanister> collectCanister(UUID id) {
        Objects.requireNonNull(id, "id");
        for (int i = canisters.size() - 1; i >= 0; i--) {
            if (canisters.get(i).id().equals(id)) {
                return Optional.of(canisters.remove(i));
            }
        }
        return Optional.empty();
    }

    /** Clears desktop entities without resetting the simulation clock or configuration. */
    public void clear() {
        residents.clear();
        corpses.clear();
        stains.clear();
        canisters.clear();
    }

    /** Advance all residents once in insertion order on the game thread. */
    public void update(double deltaSeconds) {
        if (!Double.isFinite(deltaSeconds) || deltaSeconds < 0) {
            throw new IllegalArgumentException("Time step must be finite and non-negative");
        }
        if (deltaSeconds == 0) {
            return;
        }
        // Kahan summation keeps fractional frame steps from delaying pickup by a frame.
        double adjustedDelta = deltaSeconds - timeCompensation;
        double nextTime = gameTimeSeconds + adjustedDelta;
        if (!Double.isFinite(nextTime)) {
            throw new IllegalArgumentException("Game time overflow");
        }
        timeCompensation = (nextTime - gameTimeSeconds) - adjustedDelta;
        gameTimeSeconds = nextTime;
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
