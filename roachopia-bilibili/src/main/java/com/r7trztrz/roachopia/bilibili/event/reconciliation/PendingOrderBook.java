package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;
import com.r7trztrz.roachopia.core.interaction.event.GuardInfo;
import com.r7trztrz.roachopia.core.interaction.event.GuardLevel;
import com.r7trztrz.roachopia.core.interaction.event.GuardSettlement;

import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import static java.util.concurrent.TimeUnit.NANOSECONDS;

/**
 * One serial session's verified order relationships. All writes and timer callbacks
 * run on the same dispatcher. No viewer, timestamp or amount is used for matching.
 *
 * @author Simon Tian
 */
public final class PendingOrderBook implements AutoCloseable {
    /**
     * A fallback may be enriched but its first deadline and delivery scope never change.
     *
     * @author Simon Tian
     */
    private record Pending(long start, Optional<GiftEvent> fallback, Consumer<GiftEvent> delivery) {
        boolean interactive() {
            return fallback.isPresent() && fallback.orElseThrow().kind() == GiftKind.INTERACTIVE;
        }

        boolean accepts(GiftEvent incoming, boolean receipt) {
            if (fallback.isEmpty()) return true;
            var current = fallback.orElseThrow();
            var next = OrderEvidence.of(incoming, receipt);
            var previous = OrderEvidence.of(current, false);
            return next.supersedes(previous) || (receipt && current.kind() == incoming.kind());
        }
    }

    /**
     * Keep the settlement basis without retaining the viewer or the original event.
     *
     * @author Simon Tian
     */
    private record CompletedOrder(GiftKind kind, Optional<GuardLevel> tier, long delivered, boolean confirmed) {
        private boolean compatible(GiftEvent receipt) {
            return kind == receipt.kind() && tier.equals(receipt.guard().map(GuardInfo::level));
        }
    }

    private final LinkedHashMap<OrderKey, Pending> pending = new LinkedHashMap<>();

    private final BoundedHistory<OrderKey, CompletedOrder> completed;
    private final SettlementObserver observer;
    private final EventDeduplicator history;
    private final LongSupplier clock;
    private final ScheduledExecutorService dispatcher;
    private final int capacity;
    private final long timeout;
    private ScheduledFuture<?> timer;
    private long scheduledStart;
    private boolean closed;
    private long confirmed, timedOut, early, discarded, late, duplicates;

    public PendingOrderBook(ReconciliationPolicy policy, LongSupplier clock,
                            ScheduledExecutorService dispatcher, EventDeduplicator history) {
        this(policy, clock, dispatcher, history, SettlementObserver.NONE);
    }

    PendingOrderBook(ReconciliationPolicy policy, LongSupplier clock, ScheduledExecutorService dispatcher,
                     EventDeduplicator history, SettlementObserver observer) {
        this.observer = Objects.requireNonNull(observer);
        this.clock = Objects.requireNonNull(clock);
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.history = Objects.requireNonNull(history);
        completed = new BoundedHistory<>(policy.completedCapacity(), policy.completedTtl(), clock);
        capacity = policy.pendingCapacity();
        timeout = policy.confirmationTimeout().toNanos();
    }

    /** An empty fallback means that the initial notification cannot establish a value. */
    public void register(OrderKey key, Optional<GiftEvent> fallback, Consumer<GiftEvent> delivery) {
        if (closed) return;
        Objects.requireNonNull(key);
        Objects.requireNonNull(delivery);
        var valid = fallback.filter(event -> event.interactionValue() > 0);
        long now = clock.getAsLong();
        expire(now);
        if (finished(key)) {
            duplicates++;
        } else {
            var existing = pending.get(key);
            if (existing != null) {
                if (valid.isPresent() && existing.accepts(valid.orElseThrow(), false)) {
                    pending.put(key, new Pending(existing.start(), valid, existing.delivery()));
                    if (existing.interactive()) observer.takenOver();
                } else {
                    duplicates++;
                }
            } else {
                if (pending.size() == capacity) makeSpace();
                pending.put(key, new Pending(now, valid, delivery));
            }
        }
        schedule();
    }

    /** A verified receipt can arrive before the original notification. */
    public void confirm(OrderKey key, GiftEvent receipt, Consumer<GiftEvent> delivery) {
        if (closed) return;
        Objects.requireNonNull(key);
        Objects.requireNonNull(delivery);
        if (receipt.interactionValue() <= 0) return;
        expire(clock.getAsLong());
        if (finished(key)) {
            // History can outlive the bounded correction record. Never guess the delta.
            var previous = completed.rememberedValue(key);
            if (previous == null || previous.confirmed()) {
                duplicates++;
            } else if (previous.kind() == GiftKind.INTERACTIVE && receipt.kind() == GiftKind.GUARD
                    && receipt.guard().filter(info -> info.settlement() == GuardSettlement.CONFIRMED).isPresent()) {
                // This is the only permitted cross-kind correction. Even an equal amount moves buckets.
                late++;
                completed.update(key, new CompletedOrder(GiftKind.GUARD, receipt.guard().map(GuardInfo::level),
                        previous.delivered(), true));
                observer.reclassified(previous.delivered(), receipt.interactionValue());
            } else if (!previous.compatible(receipt)) {
                observer.conflict(previous.kind());
            } else {
                late++;
                completed.update(key, new CompletedOrder(previous.kind(), previous.tier(), previous.delivered(), true));
                long difference = receipt.interactionValue() - previous.delivered();
                if (difference != 0) observer.corrected(previous.kind(), difference);
            }
        } else {
            var order = pending.get(key);
            if (order != null && !order.accepts(receipt, true)) {
                observer.conflict(order.fallback().orElseThrow().kind());
            } else {
                pending.remove(key);
                if (order != null && order.interactive() && receipt.kind() == GiftKind.GUARD) observer.takenOver();
                confirmed++;
                settle(key, Optional.of(receipt), order == null ? delivery : order.delivery(), true);
            }
        }
        schedule();
    }

    Optional<GiftEvent> fallback(OrderKey key) {
        var item = pending.get(key);
        return item == null ? Optional.empty() : item.fallback();
    }

    boolean knownGuard(OrderKey key) {
        var order = pending.get(key);
        if (order != null) return order.fallback().map(event -> event.kind() == GiftKind.GUARD).orElse(false);
        if (!completed.contains(key)) return false;
        var record = completed.rememberedValue(key);
        return record != null && record.kind() == GiftKind.GUARD;
    }

    private boolean finished(OrderKey key) {
        return completed.contains(key) || history.settled(key);
    }

    private void makeSpace() {
        for (var entry : pending.entrySet()) {
            if (entry.getValue().fallback().isPresent()) {
                early++;
                finish(entry.getKey());
                return;
            }
        }
        finish(pending.keySet().iterator().next());
    }

    private void finish(OrderKey key) {
        var order = pending.remove(key);
        settle(key, order.fallback(), order.delivery(), false);
    }

    private void settle(OrderKey key, Optional<GiftEvent> value, Consumer<GiftEvent> delivery, boolean receipt) {
        // Commit before invoking the listener. Unknown amounts never become paid events.
        if (value.isEmpty()) {
            completed.remember(key);
            discarded++;
        } else if (history.admit(key.settlementKey())) {
            var event = value.orElseThrow();
            completed.remember(key, new CompletedOrder(event.kind(), event.guard().map(GuardInfo::level),
                    event.interactionValue(), receipt));
            observer.delivered(event);
            delivery.accept(event);
        }
    }

    private void expire(long now) {
        while (!pending.isEmpty()) {
            var first = pending.entrySet().iterator().next();
            if (now - first.getValue().start() < timeout) return;
            if (first.getValue().fallback().isPresent()) timedOut++;
            finish(first.getKey());
        }
    }

    private void schedule() {
        if (pending.isEmpty()) {
            if (timer != null) timer.cancel(false);
            timer = null;
            return;
        }
        long start = pending.values().iterator().next().start();
        if (timer != null && scheduledStart == start) return;
        if (timer != null) timer.cancel(false);
        scheduledStart = start;
        long delay = Math.max(0, timeout - (clock.getAsLong() - start));
        timer = dispatcher.schedule(this::wake, delay, NANOSECONDS);
    }

    private void wake() {
        if (closed) return;
        timer = null;
        expire(clock.getAsLong());
        schedule();
    }

    public int size() { return pending.size(); }
    public long confirmed() { return confirmed; }
    public long timedOut() { return timedOut; }
    public long early() { return early; }
    public long discarded() { return discarded; }
    public long late() { return late; }
    public long duplicates() { return duplicates; }
    public long expired() { return completed.expired(); }
    public long evicted() { return completed.evicted(); }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (timer != null) timer.cancel(false);
        timer = null;
        expire(clock.getAsLong());
        while (!pending.isEmpty()) finish(pending.keySet().iterator().next());
        completed.clear();
    }
}
