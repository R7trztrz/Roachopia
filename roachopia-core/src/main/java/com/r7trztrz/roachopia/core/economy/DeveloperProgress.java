package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.EnumMap;
import java.util.List;

/**
 * Sandbox commands own a dedicated player and cannot be attached to a normal player.
 *
 * @author Simon Tian
 */
public final class DeveloperProgress {
    private final ToolCatalog catalog;
    private final PlayerState player;

    public DeveloperProgress(ToolCatalog catalog) {
        this.catalog = catalog;
        player = new PlayerState(catalog);
        unlockAll();
    }

    private DeveloperProgress(ToolCatalog catalog, PlayerState restored) {
        this.catalog = catalog;
        player = restored;
    }

    /** Rebuild a separate sandbox without granting upgrades again on every launch. */
    public static DeveloperProgress restore(ToolCatalog catalog, PlayerState source) {
        var gear = source.equipment();
        var loads = new EnumMap<ToolId, List<Corpse>>(ToolId.class);
        for (var id : gear.ownedTools()) {
            var contents = source.vacuums().contents(id);
            if (!contents.isEmpty()) {
                loads.put(id, contents);
            }
        }
        return new DeveloperProgress(catalog, PlayerState.restore(catalog, source.playerId(), source.createdAt(),
                source.wallet().balance(), gear.ownedTools(), gear.equippedTools(), loads));
    }

    public PlayerState player() {
        return player;
    }

    public void unlockAll() {
        var gear = player.equipment();
        for (var category : ToolCategory.values()) {
            ToolId selected = gear.equipped(category).id();
            for (var next = gear.nextUnlock(category); next.isPresent(); next = gear.nextUnlock(category)) {
                if (!gear.unlock(next.orElseThrow().id())) {
                    throw new IllegalStateException("Unable to unlock next tool");
                }
            }
            gear.equip(selected);
        }
    }

    public void addCoins(long amount) {
        player.wallet().credit(amount);
    }

    /** Sum unowned items, regardless of the level currently equipped. */
    public long remainingCost() {
        long total = 0;
        for (var id : ToolId.values()) {
            if (!player.equipment().owns(id)) {
                total = Math.addExact(total, catalog.get(id).price());
            }
        }
        return total;
    }

    public void fundRemaining() {
        long cost = remainingCost();
        if (player.wallet().balance() < cost) {
            setBalance(cost);
        }
    }

    public void setBalance(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("Negative sandbox balance");
        }
        long current = player.wallet().balance();
        if (current < amount) {
            addCoins(amount - current);
        } else if (current > amount) {
            player.wallet().tryDebit(current - amount);
        }
    }

    public void reset() {
        player.equipment().reset();
        player.wallet().reset();
        player.vacuums().reset();
    }
}
