package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.core.economy.Equipment;
import com.r7trztrz.roachopia.core.economy.PlayerState;
import com.r7trztrz.roachopia.core.economy.PurchaseService;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;

import java.util.function.Consumer;

/**
 * Routes the displayed intent to the authoritative game-thread operation.
 * A stale equip request must never become a paid purchase, or vice versa.
 *
 * @author Simon Tian
 */
public final class ShopCheckout {
    private final PurchaseService purchases;
    private final Equipment equipment;
    private final Consumer<ToolDefinition> onEquipped;

    public ShopCheckout(PlayerState player, Consumer<ToolDefinition> onEquipped) {
        purchases = new PurchaseService(player);
        equipment = player.equipment();
        this.onEquipped = onEquipped;
    }

    boolean submit(ShopCatalog.Product product) {
        var id = product.id();
        boolean changed = switch (product.status()) {
            case AVAILABLE -> purchases.purchase(id).successful();
            case OWNED -> equipment.equipped(id.category()).id() != id && equipment.equip(id);
            case LOCKED, INSUFFICIENT_FUNDS, EQUIPPED -> false;
        };
        if (changed) {
            onEquipped.accept(equipment.equipped(id.category()));
        }
        return changed;
    }
}
