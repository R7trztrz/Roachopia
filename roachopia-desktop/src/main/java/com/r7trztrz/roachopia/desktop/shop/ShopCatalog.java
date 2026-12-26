package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.core.economy.PlayerState;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.i18n.ToolMessages;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import com.r7trztrz.roachopia.desktop.settings.InputAction;

import java.util.List;
import java.util.Optional;

/**
 * Read-only shop queries on the game thread. A fresh lookup reflects completed
 * transactions and developer changes. PurchaseService remains the authority at checkout.
 *
 * @author Simon Tian
 */
public final class ShopCatalog {
    private final ToolCatalog tools;
    private final PlayerState player;
    private final String ejectShortcut;

    public ShopCatalog(ToolCatalog tools, PlayerState player) {
        this(tools, player, DesktopSettings.defaults());
    }

    public ShopCatalog(ToolCatalog tools, PlayerState player, DesktopSettings settings) {
        ejectShortcut = settings.shortcut(InputAction.EJECT_CANISTER).getDisplayText();
        this.tools = tools;
        this.player = player;
    }

    /**
     * Ownership and prerequisites take precedence over affordability.
     *
     * @author Simon Tian
     */
    public enum Status {
        EQUIPPED, OWNED, AVAILABLE, INSUFFICIENT_FUNDS, LOCKED;

        public String label() {
            return ShopText.label("status", this);
        }
    }

    /**
     * One immutable product card with the reason for a blocked purchase.
     *
     * @author Simon Tian
     */
    public record Product(ToolId id, String name, int level, long price, Status status,
                          Optional<ToolId> requiredTool, long shortfall) {
    }

    /**
     * Both sides refer to the same equipment slot, even when browsing locked upgrades.
     *
     * @author Simon Tian
     */
    public record Details(Product selected, Product equipped, String description, String usage,
                          List<ToolComparison.Row> rows) {
        public Details {
            rows = List.copyOf(rows);
        }
    }

    public long balance() {
        return player.wallet().balance();
    }

    public List<Product> products(ShopCategory category) {
        return category.slot().stream().flatMap(slot -> tools.toolsIn(slot).stream())
                .map(this::product).toList();
    }

    public Optional<ToolId> defaultSelection(ShopCategory category) {
        return category.slot().map(slot -> player.equipment().equipped(slot).id());
    }

    public Details details(ToolId id) {
        var selected = tools.get(id);
        var current = player.equipment().equipped(id.category());
        return new Details(product(selected), product(current), ToolMessages.description(selected),
                ToolMessages.usage(id, ejectShortcut), ToolComparison.compare(current.spec(), selected.spec()));
    }

    private Product product(ToolDefinition tool) {
        var gear = player.equipment();
        var id = tool.id();
        var required = Optional.<ToolId>empty();
        long shortfall = 0;
        Status status;
        if (gear.equipped(tool.category()).id() == id) {
            status = Status.EQUIPPED;
        } else if (gear.owns(id)) {
            status = Status.OWNED;
        } else if (!gear.canUnlock(id)) {
            status = Status.LOCKED;
            // Level one is always owned. The catalog validates consecutive levels.
            required = Optional.of(tools.toolsIn(tool.category()).get(tool.level() - 2).id());
        } else {
            shortfall = Math.max(0, tool.price() - player.wallet().balance());
            status = shortfall == 0 ? Status.AVAILABLE : Status.INSUFFICIENT_FUNDS;
        }
        return new Product(id, ToolMessages.name(id), tool.level(), tool.price(), status, required, shortfall);
    }
}
