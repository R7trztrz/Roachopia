package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolId;

/**
 * Sandbox commands own a dedicated player and cannot be attached to a normal player.
 *
 * @author Simon Tian
 */
public final class DeveloperProgress {
    private final PlayerState player;

    public DeveloperProgress(ToolCatalog catalog) {
        player = new PlayerState(catalog);
        unlockAll();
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

    public void reset() {
        player.equipment().reset();
        player.wallet().reset();
        player.vacuums().reset();
    }
}
