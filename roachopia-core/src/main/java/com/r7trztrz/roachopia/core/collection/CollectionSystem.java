package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.entity.DustCanister;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

/**
 * Coordinates transfers between the desktop and tool storage on the simulation thread.
 * The controller supplies the active tool and the last accepted pointer position.
 *
 * @author Simon Tian
 */
public final class CollectionSystem {
    /**
     * A visual reservation only. Until a drop or sale the world retains the sealed contents.
     *
     * @author Simon Tian
     */
    public record CanisterDrag(UUID id, int count, double x, double y) {
    }

    private DustCanister dragged;
    private double offsetX;
    private double offsetY;
    private final GameWorld world;
    private final CollectionState state;

    private final EnumMap<ToolId, Double> nextIntake = new EnumMap<>(ToolId.class);
    private final Consumer<Intake> intakes;

    public CollectionSystem(GameWorld world) {
        this(world, new VacuumStorage(), ignored -> {});
    }

    public CollectionSystem(GameWorld world, VacuumStorage vacuums, Consumer<Intake> intakes) {
        state = new CollectionState(vacuums);
        this.world = Objects.requireNonNull(world, "world");
        this.intakes = Objects.requireNonNull(intakes, "intakes");
    }

    /** Resolve one press synchronously, including clicks entirely between simulation frames. */
    public void grab(ToolDefinition tool, double x, double y) {
        if (!(tool.spec() instanceof ToolSpec.GrabSpec spec)) {
            throw new IllegalArgumentException("Expected a grab tool");
        }
        var targets = CollectionTargeting.grab(world, spec, x, y);
        for (var body : targets.bodies()) {
            collect(tool, body.id(), x, y);
        }
        targets.startleTarget().ifPresent(roach -> roach.startleFromImpact(x, y));
    }

    /** Resolve the swept segment once, before any later release or shop handoff. */
    public void scoop(ToolDefinition tool, double x, double y, double endX, double endY) {
        if (!(tool.spec() instanceof ToolSpec.ScoopSpec spec)) {
            throw new IllegalArgumentException("Expected a scoop");
        }
        var targets = CollectionTargeting.scoop(world, spec, state.carriedCount(), x, y, endX, endY);
        for (var target : targets) {
            collect(tool, target.id(), endX, endY);
        }
    }

    /** Check capacity before asking the world to relinquish a settled corpse. */
    boolean collect(ToolDefinition tool, UUID id, double x, double y) {
        if (!state.canAccept(tool)) {
            return false;
        }
        var corpse = world.collectCorpse(id);
        if (corpse.isEmpty()) {
            return false;
        }
        if (state.store(tool, corpse.get())) {
            ejectCanister(tool, x, y);
        }
        return true;
    }

    /** Try one due intake and report the next boundary. Empty space earns no time credit. */
    public double vacuum(ToolDefinition tool, double x, double y, double endX, double endY, double remaining) {
        if (!(tool.spec() instanceof ToolSpec.VacuumSpec spec) || !state.canAccept(tool)) {
            return Double.POSITIVE_INFINITY;
        }
        double now = world.gameTimeSeconds();
        double deadline = nextIntake.getOrDefault(tool.id(), 0.0);
        if (deadline > Math.nextUp(now)) {
            return deadline - now;
        }
        var target = CollectionTargeting.vacuum(world, spec, x, y);
        if (target.isEmpty()) {
            return CollectionTargeting.nextContact(world, spec, x, y, endX, endY, remaining);
        }
        var body = target.orElseThrow();
        if (!collect(tool, body.id(), x, y)) {
            return Double.POSITIVE_INFINITY;
        }
        nextIntake.put(tool.id(), now + spec.intakeIntervalSeconds());
        intakes.accept(new Intake(tool.id(), body, x, y, now));
        return spec.intakeIntervalSeconds();
    }

    /** Called only after the wallet accepts the complete sale. */
    public void clearVacuumLoad(ToolId id) {
        state.clearLoad(id);
    }

    /** Reverse paint order gives the topmost sealed load priority. */
    public boolean beginDrag(double x, double y, double halfWidth, double halfHeight, double minimumAge) {
        var target = canisterAt(x, y, halfWidth, halfHeight, minimumAge);
        if (target == null) {
            return false;
        }
        dragged = target;
        offsetX = target.x() - x;
        offsetY = target.y() - y;
        return true;
    }

    public Optional<CanisterDrag> previewCanister(double x, double y, double halfWidth, double halfHeight,
                                                  double minimumAge) {
        return Optional.ofNullable(canisterAt(x, y, halfWidth, halfHeight, minimumAge))
                .map(can -> new CanisterDrag(can.id(), can.count(), can.x(), can.y()));
    }

    private DustCanister canisterAt(double x, double y, double halfWidth, double halfHeight, double minimumAge) {
        if (dragged != null || state.carriedCount() != 0) {
            return null;
        }
        var cans = world.canisters();
        for (int i = cans.size() - 1; i >= 0; i--) {
            var can = cans.get(i);
            if (can.ageSeconds(world.gameTimeSeconds()) < minimumAge) {
                continue;
            }
            if (Math.abs(can.x() - x) <= halfWidth && Math.abs(can.y() - y) <= halfHeight) {
                return can;
            }
        }
        return null;
    }

    public boolean dragging() {
        return dragged != null;
    }

    public Optional<CanisterDrag> dragAt(double x, double y) {
        if (dragged == null) {
            return Optional.empty();
        }
        // Keep the center reachable even when the user grips the very edge of the jar.
        double centerX = Math.max(0, Math.min(world.width(), x + offsetX));
        double centerY = Math.max(0, Math.min(world.height(), y + offsetY));
        return Optional.of(new CanisterDrag(dragged.id(), dragged.count(), centerX, centerY));
    }

    public void cancelDrag() {
        dragged = null;
    }

    public void dropCanister(double x, double y) {
        dragAt(x, y).ifPresent(position -> dragged.reposition(position.x(), position.y()));
        cancelDrag();
    }

    /** Validate ownership before crediting. A failed credit leaves the original canister intact. */
    public Optional<DustCanister> sellDragged(LongConsumer credit) {
        if (dragged == null || !world.canisters().contains(dragged)) {
            return Optional.empty();
        }
        credit.accept(dragged.totalSaleValue());
        var sold = world.collectCanister(dragged.id());
        cancelDrag();
        return sold;
    }

    public boolean ejectCanister(ToolDefinition tool, double x, double y) {
        if (!(tool.spec() instanceof ToolSpec.VacuumSpec vacuum) || !vacuum.autoEject()) {
            return false;
        }
        var load = state.vacuumLoad(tool.id());
        if (load.isEmpty()) {
            return false;
        }
        world.addCanister(DustCanister.eject(x, y, load, world.gameTimeSeconds()));
        state.clearLoad(tool.id());
        return true;
    }

    /** Preserve draw order and release each item only after the world accepts it. */
    public void dropCarried(double x, double y) {
        state.transferCarried(corpse -> world.dropCorpse(corpse, x, y));
    }

    /** Clearing the desktop discards temporary cargo but preserves internal vacuum loads. */
    public void discardCarried() {
        state.discardCarried();
    }

    public List<Corpse> carriedCorpses() {
        return state.carriedCorpses();
    }

    public List<Corpse> vacuumLoad(ToolId id) {
        return state.vacuumLoad(id);
    }
}
