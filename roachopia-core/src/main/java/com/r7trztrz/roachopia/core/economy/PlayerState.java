package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.collection.VacuumStorage;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolId;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Durable player progress shared by gameplay and commerce. World and input state stay local.
 *
 * @author Simon Tian
 */
public final class PlayerState {
    private final UUID playerId;
    private final Instant createdAt;
    private final Equipment equipment;
    private final Wallet wallet;
    private final VacuumStorage vacuums;

    public PlayerState(ToolCatalog catalog) {
        this(new Equipment(catalog), new Wallet());
    }

    public PlayerState(Equipment equipment, Wallet wallet) {
        this(UUID.randomUUID(), Instant.now(), equipment, wallet, new VacuumStorage());
    }

    private PlayerState(UUID playerId, Instant createdAt, Equipment equipment, Wallet wallet, VacuumStorage vacuums) {
        this.playerId = Objects.requireNonNull(playerId);
        this.createdAt = Objects.requireNonNull(createdAt);
        this.equipment = Objects.requireNonNull(equipment);
        this.wallet = Objects.requireNonNull(wallet);
        this.vacuums = Objects.requireNonNull(vacuums);
    }

    /** Publish a new player only after all components have been validated. */
    public static PlayerState restore(ToolCatalog catalog, UUID id, Instant createdAt, long balance,
                                      Set<ToolId> owned, Map<ToolCategory, ToolId> equipped,
                                      Map<ToolId, List<Corpse>> loads) {
        if (balance < 0) {
            throw new IllegalArgumentException("Negative saved balance");
        }
        var gear = Equipment.restore(catalog, owned, equipped);
        var storage = VacuumStorage.restore(catalog, gear.ownedTools(), loads);
        var wallet = new Wallet();
        wallet.credit(balance);
        return new PlayerState(id, createdAt, gear, wallet, storage);
    }

    public UUID playerId() {
        return playerId;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Equipment equipment() {
        return equipment;
    }

    public Wallet wallet() {
        return wallet;
    }

    public VacuumStorage vacuums() {
        return vacuums;
    }
}
