package com.r7trztrz.roachopia.core.tool;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.entity.DustCanister;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.UUID;

/**
 * Coordinates pointer tools on the game thread. The world clock drives both cooldowns
 * and committed actions, so neither advances while the simulation is paused.
 *
 * @author Simon Tian
 */
public final class ToolController {
    /**
     * A one-shot action with its original tool and target, ready for a gameplay handler.
     *
     * @author Simon Tian
     */
    public record Action(ToolDefinition tool, double x, double y, double dueSeconds) {
    }

    /**
     * A drag segment captured between simulation frames, including the final move before release.
     *
     * @author Simon Tian
     */
    public record WipeMotion(long gesture, ToolSpec.WipeSpec spec, double x, double y, double endX, double endY) {
    }

    private final ArrayDeque<WipeMotion> motions = new ArrayDeque<>();
    private long gesture;
    private final Equipment equipment;
    private final GameWorld world;
    private final EnumMap<ToolId, Double> readyAt = new EnumMap<>(ToolId.class);
    private final PriorityQueue<Action> pending = new PriorityQueue<>(Comparator.comparingDouble(Action::dueSeconds));
    private final List<Corpse> carried = new ArrayList<>();
    private final EnumMap<ToolId, List<Corpse>> vacuumLoads = new EnumMap<>(ToolId.class);
    private ToolCategory selected;
    private ToolDefinition continuous;
    private boolean pressed;
    private long pressedRevision;
    private double x;
    private double y;

    public ToolController(Equipment equipment, GameWorld world) {
        this.equipment = Objects.requireNonNull(equipment, "equipment");
        this.world = Objects.requireNonNull(world, "world");
    }

    public Optional<ToolDefinition> selectedTool() {
        return selected == null ? Optional.empty() : Optional.of(equipment.equipped(selected));
    }

    /** Selecting the same slot again returns control to the system pointer. */
    public void toggle(ToolCategory category) {
        Objects.requireNonNull(category, "category");
        boolean deselect = selected == category;
        putAway();
        if (!deselect) {
            selected = category;
        }
    }

    /** Also used when opening the shop or hiding the overlay. */
    public void putAway() {
        release();
        selected = null;
    }

    public void moveTo(double x, double y) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException("Pointer coordinates must be finite");
        }
        // Drop temporary cargo at its last position before accepting new input.
        cancelReplacedPress();
        if (continuous != null && continuous.spec() instanceof ToolSpec.WipeSpec wipe
                && (this.x != x || this.y != y)) {
            motions.add(new WipeMotion(gesture, wipe, this.x, this.y, x, y));
        }
        this.x = x;
        this.y = y;
    }

    /** Distinguishes a release and a fresh press of the same tool within one frame. */
    public long gesture() {
        return gesture;
    }

    public Optional<WipeMotion> pollWipeMotion() {
        return Optional.ofNullable(motions.poll());
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double remainingCooldown(ToolId id) {
        Objects.requireNonNull(id, "id");
        double deadline = readyAt.getOrDefault(id, 0.0);
        return reached(deadline) ? 0 : deadline - world.gameTimeSeconds();
    }

    private boolean reached(double deadline) {
        // Frame accumulation and deadline addition can round one representable value apart.
        return deadline <= Math.nextUp(world.gameTimeSeconds());
    }

    /** Accepts one press per release. Even a missed shot consumes its full cooldown. */
    public boolean press(double x, double y) {
        moveTo(x, y);
        if (selected == null || pressed) {
            return false;
        }
        ToolDefinition tool = equipment.equipped(selected);
        if (remainingCooldown(tool.id()) > 0) {
            return false;
        }
        gesture++;
        pressed = true;
        pressedRevision = equipment.revision(selected);
        double now = world.gameTimeSeconds();
        if (tool.spec() instanceof ToolSpec.StrikeSpec strike) {
            readyAt.put(tool.id(), now + strike.cooldownSeconds());
            pending.add(new Action(tool, x, y, now + strike.impactDelaySeconds()));
        } else if (tool.spec() instanceof ToolSpec.ChainLightningSpec lightning) {
            readyAt.put(tool.id(), now + lightning.cooldownSeconds());
            pending.add(new Action(tool, x, y, now));
        } else if (tool.spec() instanceof ToolSpec.SprayCleanSpec) {
            pending.add(new Action(tool, x, y, now));
        } else {
            continuous = tool;
        }
        return true;
    }

    /** Continuous handlers use the current pointer only while the original tool remains held. */
    public Optional<ToolDefinition> activeContinuousTool() {
        cancelReplacedPress();
        return Optional.ofNullable(continuous);
    }

    private void cancelReplacedPress() {
        if (pressed && pressedRevision != equipment.revision(selected)) {
            release();
        }
    }

    /** The timeline owns world updates. This queue only provides its next boundary. */
    public double secondsUntilNextAction() {
        var next = pending.peek();
        if (next == null) {
            return Double.POSITIVE_INFINITY;
        }
        return reached(next.dueSeconds()) ? 0 : next.dueSeconds() - world.gameTimeSeconds();
    }

    /** Poll until empty each frame, including frames with no selected tool. */
    public Optional<Action> pollReadyAction() {
        Action first = pending.peek();
        if (first == null || !reached(first.dueSeconds())) {
            return Optional.empty();
        }
        return Optional.of(pending.remove());
    }

    /** Transfers a target selected by the pickup handler, respecting its death delay. */
    public boolean collect(UUID id) {
        Objects.requireNonNull(id, "id");
        if (activeContinuousTool().isEmpty()) {
            return false;
        }
        List<Corpse> destination = carried;
        int capacity;
        if (continuous.spec() instanceof ToolSpec.GrabSpec grab) {
            capacity = grab.capacity();
        } else if (continuous.spec() instanceof ToolSpec.ScoopSpec scoop) {
            capacity = scoop.capacity();
        } else if (continuous.spec() instanceof ToolSpec.VacuumSpec vacuum) {
            capacity = vacuum.capacity();
            destination = vacuumLoads.computeIfAbsent(continuous.id(), key -> new ArrayList<>());
        } else {
            return false;
        }
        if (destination.size() >= capacity) {
            return false;
        }
        Optional<Corpse> corpse = world.collectCorpse(id);
        if (corpse.isEmpty()) {
            return false;
        }
        destination.add(corpse.get());
        if (continuous.spec() instanceof ToolSpec.VacuumSpec vacuum && vacuum.autoEject()
                && destination.size() == capacity) {
            ejectCanister();
        }
        return true;
    }

    public List<Corpse> carriedCorpses() {
        cancelReplacedPress();
        return List.copyOf(carried);
    }

    public List<Corpse> vacuumLoad(ToolId id) {
        return List.copyOf(vacuumLoads.getOrDefault(Objects.requireNonNull(id, "id"), List.of()));
    }

    /** Ejects the current power vacuum's load, including when the trigger is released. */
    public boolean ejectCanister() {
        ToolDefinition tool = selectedTool().orElse(null);
        if (tool == null || !(tool.spec() instanceof ToolSpec.VacuumSpec vacuum) || !vacuum.autoEject()) {
            return false;
        }
        List<Corpse> load = vacuumLoads.get(tool.id());
        if (load == null || load.isEmpty()) {
            return false;
        }
        world.addCanister(DustCanister.eject(x, y, load));
        load.clear();
        return true;
    }

    /** Discards pending desktop interactions without emptying equipped vacuum storage. */
    public void clearDesktop() {
        pending.clear();
        motions.clear();
        carried.clear();
        putAway();
        world.clear();
    }

    public void release() {
        pressed = false;
        continuous = null;
        for (Corpse corpse : carried) {
            world.dropCorpse(corpse, x, y);
        }
        carried.clear();
    }
}
