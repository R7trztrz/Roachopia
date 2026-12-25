package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.collection.CollectionSystem;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolId;

import java.util.List;
import java.util.Objects;

/**
 * Settles owned cargo on the simulation thread. Callers cannot resubmit an old
 * snapshot or supply their own price.
 *
 * @author Simon Tian
 */
public final class SaleService {
    private final Wallet wallet;
    private final CollectionSystem collection;

    public SaleService(Wallet wallet, CollectionSystem collection) {
        this.wallet = Objects.requireNonNull(wallet);
        this.collection = Objects.requireNonNull(collection);
    }

    /** Check both sums before releasing any cargo. A zero-value batch is still a sale. */
    public boolean sellCarried() {
        return settle(collection.carriedCorpses(), collection::discardCarried);
    }

    public boolean sellCanister() {
        return collection.sellDragged(wallet::credit);
    }

    public boolean sellVacuum(ToolId id) {
        return settle(collection.vacuumLoad(id), () -> collection.clearVacuumLoad(id));
    }

    private boolean settle(List<Corpse> bodies, Runnable release) {
        if (bodies.isEmpty()) {
            return false;
        }
        long proceeds = 0;
        for (var corpse : bodies) {
            proceeds = Math.addExact(proceeds, corpse.saleValue());
        }
        wallet.credit(proceeds);
        release.run();
        return true;
    }
}
