package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.OrderKey;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;

import java.util.Optional;

/**
 * A verified display reference may identify a guard echo without being payable.
 * Only SINGLE contains a complete candidate for later order reconciliation.
 *
 * @author Simon Tian
 */
record DisplayOrder(Optional<OrderKey> key, Status status, Optional<Item> item) implements CommandPayload {
    /**
     * Mutually exclusive observation outcomes, retained even when no candidate is emitted.
     *
     * @author Simon Tian
     */
    enum Status { SINGLE, INVALID, MISSING_ID, IDENTITY_CONFLICT, MULTIPLE, BLIND, BATCH, COMBO, AMOUNT_CONFLICT }

    /**
     * Validated single-item value in gold seeds. No raw account or command data.
     *
     * @author Simon Tian
     */
    record Item(long giftId, String name, long value, LiveUser user) {
        @Override public String toString() { return "Item[redacted]"; }
    }

    DisplayOrder {
        if (item.isPresent() != (status == Status.SINGLE) || (item.isPresent() && key.isEmpty())) {
            throw new IllegalArgumentException("Inconsistent display classification");
        }
    }
}
