package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType;
import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Reconciliation;
import com.r7trztrz.roachopia.core.live.LiveSession;

import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.LongSupplier;

/**
 * Owns admission and order state across attempts of one logical session.
 * Only verified provider relationships may enter the pending book.
 *
 * @author Simon Tian
 */
public final class SessionOrders implements AutoCloseable {
    private final EventDeduplicator history;
    private final PendingOrderBook pending;
    private long overflows;
    private boolean closed;

    public SessionOrders(ReconciliationPolicy policy, LongSupplier clock, ScheduledExecutorService dispatcher) {
        this(policy, clock, dispatcher, SettlementObserver.NONE);
    }

    public SessionOrders(ReconciliationPolicy policy, LongSupplier clock, ScheduledExecutorService dispatcher,
                         SettlementObserver observer) {
        history = new EventDeduplicator(policy, clock);
        pending = new PendingOrderBook(policy, clock, dispatcher, history, observer);
    }

    public boolean admit(LiveEvent event) {
        return !closed && history.admit(event);
    }

    public boolean admitGift(GiftEvent gift, EventKey key) {
        var amount = gift.paymentType() == GiftPaymentType.UNKNOWN
                ? OptionalLong.empty() : OptionalLong.of(gift.interactionValue());
        return !closed && history.admitGift(key, amount, gift.blindBox().isPresent());
    }

    public long amountConflicts() {
        return history.amountConflicts();
    }

    /** Check the entire amount before reserving any event identity. */
    public OptionalLong checkedTotal(long unitValue, long quantity) {
        if (closed || unitValue < 0 || quantity <= 0) return OptionalLong.empty();
        try {
            return OptionalLong.of(Math.multiplyExact(unitValue, quantity));
        } catch (ArithmeticException overflow) {
            overflows++;
            return OptionalLong.empty();
        }
    }

    public void register(LiveSession.Attempt attempt, OrderKey key, Optional<GiftEvent> fallback) {
        if (closed || !attempt.isJoined() || fallback.filter(event -> !attempt.accepts(event)).isPresent()) return;
        pending.register(key, fallback, attempt.reserveSettlement());
    }

    public void confirm(LiveSession.Attempt attempt, OrderKey key, GiftEvent receipt) {
        if (!closed && attempt.accepts(receipt)) pending.confirm(key, receipt, attempt.reserveSettlement());
    }

    public Optional<GiftEvent> fallback(OrderKey key) {
        return pending.fallback(key);
    }

    public boolean knownGuard(OrderKey key) {
        return pending.knownGuard(key);
    }

    public Reconciliation snapshot() {
        return new Reconciliation(history.duplicateDanmaku(), history.duplicateGifts() + pending.duplicates(),
                history.missingIds(), pending.size(), pending.confirmed(), pending.timedOut(), pending.early(),
                pending.discarded(), pending.late(), history.evicted() + pending.evicted(),
                history.expired() + pending.expired(), overflows);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        pending.close();
        history.clear();
    }
}
