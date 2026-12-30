package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.SessionOrders;
import com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType;

import java.util.Optional;

import static com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType.*;

/**
 * Host-side value for the entire quantity. Never infer the actual payment.
 *
 * @author Simon Tian
 */
record GiftValuation(GiftPaymentType type, long value) {
    static Optional<GiftValuation> ordinary(GiftItem item, SessionOrders orders) {
        var amount = item.price().isPresent()
                ? orders.checkedTotal(item.price().getAsLong(), item.quantity()) : item.total();
        if (item.price().isPresent() && amount.isEmpty()) return Optional.empty();
        if ("silver".equals(item.currency())) return Optional.of(new GiftValuation(FREE, 0));
        if (!"gold".equals(item.currency()) || amount.isEmpty()
                || (amount.getAsLong() == 0 && item.total().orElse(0) > 0)) {
            return Optional.of(new GiftValuation(UNKNOWN, 0));
        }
        long value = amount.getAsLong();
        return Optional.of(new GiftValuation(value == 0 ? FREE : PAID, value));
    }
}
