package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.SettlementObserver;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Revenue;

import java.math.BigInteger;
import java.util.EnumMap;

/**
 * Session-confined totals for admitted events and subsequent statistical adjustments.
 *
 * @author Simon Tian
 */
final class RevenueTracker implements SettlementObserver {
    private final EnumMap<GiftKind, BigInteger> delivered = new EnumMap<>(GiftKind.class);
    private final EnumMap<GiftKind, BigInteger> corrected = new EnumMap<>(GiftKind.class);
    private final SettlementObserver counts;

    RevenueTracker(SettlementObserver counts) {
        this.counts = counts;
        for (var kind : GiftKind.values()) {
            delivered.put(kind, BigInteger.ZERO);
            corrected.put(kind, BigInteger.ZERO);
        }
    }

    @Override
    public void delivered(GiftEvent event) {
        var amount = BigInteger.valueOf(event.interactionValue());
        delivered.merge(event.kind(), amount, BigInteger::add);
        corrected.merge(event.kind(), amount, BigInteger::add);
        counts.delivered(event);
    }

    @Override
    public void corrected(GiftKind kind, long difference) {
        corrected.merge(kind, BigInteger.valueOf(difference), BigInteger::add);
        counts.corrected(kind, difference);
    }

    @Override
    public void conflict(GiftKind kind) {
        counts.conflict(kind);
    }

    Revenue snapshot() {
        return new Revenue(delivered, corrected);
    }
}
