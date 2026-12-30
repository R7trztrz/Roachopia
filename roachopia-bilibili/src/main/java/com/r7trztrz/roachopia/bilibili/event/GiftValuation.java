package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.SessionOrders;
import com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType;

import java.util.Optional;
import java.util.OptionalLong;

import static com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType.*;

/**
 * Host-side value for the entire quantity. Never infer the actual payment.
 *
 * @author Simon Tian
 */
record GiftValuation(GiftPaymentType type, long value) {
    static Optional<GiftValuation> calculate(GiftItem item, boolean blind, SessionOrders orders) {
        // A blind total can represent purchase cost even for a zero-value reward.
        var fallback = blind ? OptionalLong.empty() : item.total();
        var amount = item.price().isPresent()
                ? orders.checkedTotal(item.price().getAsLong(), item.quantity()) : fallback;
        if (item.price().isPresent() && amount.isEmpty()) return Optional.empty();
        if ("silver".equals(item.currency())) return Optional.of(new GiftValuation(FREE, 0));
        if (!"gold".equals(item.currency()) || amount.isEmpty()
                || (amount.getAsLong() == 0 && fallback.orElse(0) > 0)) {
            return Optional.of(new GiftValuation(UNKNOWN, 0));
        }
        long value = amount.getAsLong();
        return Optional.of(new GiftValuation(value == 0 ? FREE : PAID, value));
    }
}
