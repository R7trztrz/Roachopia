package com.r7trztrz.roachopia.core.tool;

import com.r7trztrz.roachopia.core.collection.CollectionSystem;
import com.r7trztrz.roachopia.core.collection.CollectionSystem.CanisterDrag;
import com.r7trztrz.roachopia.core.collection.Intake;
import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.PlayerState;
import com.r7trztrz.roachopia.core.economy.SaleResult;
import com.r7trztrz.roachopia.core.economy.SaleService;
import com.r7trztrz.roachopia.core.economy.Wallet;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.world.GameWorld;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Coordinates pointer tools on the game thread. The world clock drives both cooldowns
 * and committed actions, so neither advances while the simulation is paused.
 *
 * @author Simon Tian
 */
public final class ToolController {
    /**
     * A drag segment captured between simulation frames, including the final move before release.
     *
     * @author Simon Tian
     */
    public record WipeMotion(long gesture, ToolSpec.WipeSpec spec, double x, double y, double endX, double endY) {
    }

    private final ToolInputState input = new ToolInputState();
    private final ToolCooldowns cooldowns = new ToolCooldowns();
    private final Equipment equipment;
    private final GameWorld world;
    private final ToolActionQueue pending = new ToolActionQueue();
    private final CollectionSystem collection;
    private final SaleService sales;
    private Consumer<SaleResult> onSale = ignored -> {};
    private ToolCategory selected;

    public ToolController(Equipment equipment, GameWorld world) {
        this(equipment, world, new Wallet());
    }

    public ToolController(Equipment equipment, GameWorld world, Wallet wallet) {
        this(equipment, world, wallet, ignored -> {});
    }

    public ToolController(Equipment equipment, GameWorld world, Wallet wallet, Consumer<Intake> intakes) {
        this(new PlayerState(equipment, wallet), world, intakes);
    }

    public ToolController(PlayerState player, GameWorld world, Consumer<Intake> intakes) {
        this.equipment = player.equipment();
        this.world = Objects.requireNonNull(world, "world");
        this.collection = new CollectionSystem(world, player.vacuums(), intakes);
        this.sales = new SaleService(player.wallet(), collection);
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
        moveTo(x, y, true);
    }

    /** Control surfaces can reposition held cargo without sweeping the ground underneath. */
    public void moveTo(double x, double y, boolean sweepGround) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException("Pointer coordinates must be finite");
        }
        // Drop temporary cargo at its last position before accepting new input.
        synchronizeEquipment();
        if (sweepGround && (x != x() || y != y())) {
            var tool = input.continuousTool().orElse(null);
            if (tool != null && tool.spec() instanceof ToolSpec.ScoopSpec) {
                collection.scoop(tool, x(), y(), x, y);
            }
        }
        input.moveTo(x, y);
    }

    /** Distinguishes a release and a fresh press of the same tool within one frame. */
    public long gesture() {
        return input.gesture();
    }

    public Optional<WipeMotion> pollWipeMotion() {
        return input.pollWipeMotion();
    }

    public double x() {
        return input.x();
    }

    public double y() {
        return input.y();
    }

    public double remainingCooldown(ToolId id) {
        Objects.requireNonNull(id, "id");
        return cooldowns.remaining(id, world.gameTimeSeconds());
    }

    /** Accepts one press per release. Even a missed shot consumes its full cooldown. */
    public boolean press(double x, double y) {
        moveTo(x, y);
        if (selected == null || input.pressed()) {
            return false;
        }
        ToolDefinition tool = equipment.equipped(selected);
        if (remainingCooldown(tool.id()) > 0) {
            return false;
        }
        ToolDefinition continuous = null;
        double now = world.gameTimeSeconds();
        if (tool.spec() instanceof ToolSpec.StrikeSpec strike) {
            cooldowns.start(tool.id(), now, strike.cooldownSeconds());
            pending.add(new ToolAction(tool, x, y, now + strike.impactDelaySeconds()));
        } else if (tool.spec() instanceof ToolSpec.ChainLightningSpec lightning) {
            cooldowns.start(tool.id(), now, lightning.cooldownSeconds());
            pending.add(new ToolAction(tool, x, y, now));
        } else if (tool.spec() instanceof ToolSpec.SprayCleanSpec) {
            pending.add(new ToolAction(tool, x, y, now));
        } else {
            continuous = tool;
        }
        input.press(equipment.revision(selected), continuous);
        if (tool.spec() instanceof ToolSpec.GrabSpec) {
            collection.grab(tool, x, y);
        } else if (tool.spec() instanceof ToolSpec.ScoopSpec) {
            collection.scoop(tool, x, y, x, y);
        } else if (tool.spec() instanceof ToolSpec.VacuumSpec) {
            collection.vacuum(tool, x, y, x, y, 0);
        }
        return true;
    }

    /** A replaced tool is inactive even before the next simulation update. */
    public Optional<ToolDefinition> activeContinuousTool() {
        return replacedPress() ? Optional.empty() : input.continuousTool();
    }

    private boolean replacedPress() {
        return selected != null && input.replaced(equipment.revision(selected));
    }

    /** End obsolete gestures at an explicit update boundary, never during rendering. */
    public void synchronizeEquipment() {
        if (replacedPress()) {
            release();
        }
    }

    /** The timeline owns world updates. This queue only provides its next boundary. */
    public double secondsUntilNextAction() {
        return pending.secondsUntilNext(world.gameTimeSeconds());
    }

    /** Poll until empty each frame, including frames with no selected tool. */
    public Optional<ToolAction> pollReadyAction() {
        return pending.pollReady(world.gameTimeSeconds());
    }

    /** Use the interpolated pointer at the current simulation boundary. */
    public double advanceVacuum(double startX, double startY, double remaining) {
        var held = input.continuousTool().orElse(null);
        return held != null && held.spec() instanceof ToolSpec.VacuumSpec
                ? collection.vacuum(held, startX, startY, x(), y(), remaining)
                : Double.POSITIVE_INFINITY;
    }

    private boolean canStartDrag() {
        return !input.pressed() && (selected == null || selected == ToolCategory.COLLECTION);
    }

    /** Read the same topmost eligible jar without changing the gesture or equipment. */
    public Optional<CanisterDrag> previewCanister(double x, double y, double halfWidth, double halfHeight,
                                                  double minimumAge) {
        return canStartDrag() ? collection.previewCanister(x, y, halfWidth, halfHeight, minimumAge)
                : Optional.empty();
    }

    /** A fresh pointer press may select a canister before starting a collection tool. */
    public boolean beginCanisterDrag(double x, double y, double halfWidth, double halfHeight, double minimumAge) {
        synchronizeEquipment();
        if (!canStartDrag() || !collection.beginDrag(x, y, halfWidth, halfHeight, minimumAge)) {
            return false;
        }
        input.moveTo(x, y);
        input.press(selected == null ? 0 : equipment.revision(selected), null);
        return true;
    }

    public boolean draggingCanister() {
        return collection.dragging();
    }

    public Optional<CanisterDrag> canisterDrag() {
        return collection.dragAt(x(), y());
    }

    public void dropCanister() {
        synchronizeEquipment();
        collection.dropCanister(x(), y());
    }

    public boolean sellCanister() {
        synchronizeEquipment();
        return completeSale(sales.sellCanister());
    }

    /** Loaded vacuums can be sold even after the trigger was released. */
    public boolean sellVacuum() {
        var tool = selectedTool().orElse(null);
        return !collection.dragging() && tool != null && tool.spec() instanceof ToolSpec.VacuumSpec
                && completeSale(sales.sellVacuum(tool.id()));
    }

    /** End a successful handoff before a later mouse release can drop the same bodies. */
    public boolean sellCarried() {
        synchronizeEquipment();
        return completeSale(sales.sellCarried());
    }

    public void onSale(Consumer<SaleResult> listener) {
        onSale = Objects.requireNonNull(listener);
    }

    private boolean completeSale(Optional<SaleResult> result) {
        if (result.isEmpty()) {
            return false;
        }
        input.release();
        onSale.accept(result.orElseThrow());
        return true;
    }

    public List<Corpse> carriedCorpses() {
        return collection.carriedCorpses();
    }

    public List<Corpse> vacuumLoad(ToolId id) {
        return collection.vacuumLoad(id);
    }

    /** Ejects the current power vacuum's load, including when the trigger is released. */
    public boolean ejectCanister() {
        var tool = selectedTool().orElse(null);
        return !collection.dragging() && tool != null && collection.ejectCanister(tool, x(), y());
    }

    /** Discards pending desktop interactions without emptying equipped vacuum storage. */
    public void clearDesktop() {
        pending.clear();
        input.clear();
        collection.cancelDrag();
        collection.discardCarried();
        selected = null;
        world.clear();
    }

    public void release() {
        input.release();
        collection.cancelDrag();
        collection.dropCarried(x(), y());
    }
}
