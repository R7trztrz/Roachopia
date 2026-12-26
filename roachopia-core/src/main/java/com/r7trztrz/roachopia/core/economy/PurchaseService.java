package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.Objects;

/**
 * Settles upgrades on the simulation thread. Only the player's catalog supplies prices.
 * All checks and mutations finish before the caller can publish a receipt or save progress.
 *
 * @author Simon Tian
 */
public final class PurchaseService {
    private final Equipment equipment;
    private final Wallet wallet;

    public PurchaseService(PlayerState player) {
        equipment = player.equipment();
        wallet = player.wallet();
    }

    /** Recheck ownership on every click, including requests from an outdated shop card. */
    public PurchaseResult purchase(ToolId id) {
        Objects.requireNonNull(id, "id");
        if (equipment.owns(id)) {
            return rejected(id, PurchaseStatus.ALREADY_OWNED);
        }
        var next = equipment.nextUnlock(id.category());
        if (next.isEmpty() || next.get().id() != id) {
            return rejected(id, PurchaseStatus.PREREQUISITE_NOT_MET);
        }
        long price = next.get().price();
        if (!wallet.tryDebit(price)) {
            return rejected(id, PurchaseStatus.INSUFFICIENT_FUNDS);
        }
        if (!equipment.unlock(id)) {
            // Preserve the balance if the equipment rules ever reject a validated request.
            wallet.credit(price);
            throw new IllegalStateException("Validated upgrade was rejected: " + id);
        }
        return new PurchaseResult(id, PurchaseStatus.SUCCESS, price, wallet.balance());
    }

    private PurchaseResult rejected(ToolId id, PurchaseStatus status) {
        return new PurchaseResult(id, status, 0, wallet.balance());
    }
}
