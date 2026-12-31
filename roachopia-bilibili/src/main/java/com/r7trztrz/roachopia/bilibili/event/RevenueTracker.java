package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.SettlementObserver;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Revenue;

import java.math.BigInteger;
import java.util.EnumMap;
import java.util.List;

/**
 * Session-confined totals for admitted events and subsequent statistical adjustments.
 *
 * @author Simon Tian
 */
final class RevenueTracker implements SettlementObserver {
    private final EnumMap<GiftKind, BigInteger> delivered = new EnumMap<>(GiftKind.class);
    private final EnumMap<GiftKind, BigInteger> corrected = new EnumMap<>(GiftKind.class);
    private final List<SettlementObserver> observers;

    RevenueTracker(SettlementObserver... observers) {
        this.observers = List.of(observers);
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
        for (var observer : observers) observer.delivered(event);
    }

    @Override
    public void corrected(GiftKind kind, long difference) {
        corrected.merge(kind, BigInteger.valueOf(difference), BigInteger::add);
        for (var observer : observers) observer.corrected(kind, difference);
    }

    @Override
    public void conflict(GiftKind kind) {
        for (var observer : observers) observer.conflict(kind);
    }

    @Override
    public void takenOver() {
        for (var observer : observers) observer.takenOver();
    }

    @Override
    public void reclassified(long originalValue, long guardValue) {
        corrected.merge(GiftKind.INTERACTIVE, BigInteger.valueOf(originalValue).negate(), BigInteger::add);
        corrected.merge(GiftKind.GUARD, BigInteger.valueOf(guardValue), BigInteger::add);
        for (var observer : observers) observer.reclassified(originalValue, guardValue);
    }

    Revenue snapshot() {
        return new Revenue(delivered, corrected);
    }
}
