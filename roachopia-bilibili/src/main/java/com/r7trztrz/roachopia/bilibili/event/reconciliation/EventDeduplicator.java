package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;

import java.util.OptionalLong;
import java.util.function.LongSupplier;

import static com.r7trztrz.roachopia.bilibili.event.reconciliation.EventKey.Domain.*;

/**
 * Serial, session-scoped admission after validation and before listener delivery.
 * Events without a reliable identity deliberately bypass history.
 *
 * @author Simon Tian
 */
public final class EventDeduplicator {
    /**
     * A pending box needs evidence of an opened reward before settlement.
     *
     * @author Simon Tian
     */
    private record GiftValue(OptionalLong amount, boolean blind) {}

    private final BoundedHistory<EventKey, Void> chats;
    private final BoundedHistory<EventKey, GiftValue> gifts;
    private long duplicateDanmaku;
    private long duplicateGifts;
    private long missingIds;
    private long amountConflicts;

    long amountConflicts() { return amountConflicts; }

    /** Unknown value can be resolved once without extending the original TTL. */
    boolean admitGift(EventKey key, OptionalLong amount, boolean blind) {
        var incoming = new GiftValue(amount, blind);
        if (gifts.remember(key, incoming)) return true;
        var previous = gifts.rememberedValue(key);
        if (previous != null && previous.amount().isEmpty()) {
            // An ordinary echo cannot prove the value of a known box reward.
            if (amount.isPresent() && (!previous.blind() || blind)) {
                gifts.update(key, incoming);
                return true;
            }
            if (blind && !previous.blind()) gifts.update(key, incoming);
        } else if (previous != null && amount.isPresent() && !previous.amount().equals(amount)) {
            amountConflicts++;
        }
        duplicateGifts++;
        return false;
    }

    public EventDeduplicator(ReconciliationPolicy policy, LongSupplier clock) {
        chats = new BoundedHistory<>(policy.danmakuCapacity(), policy.danmakuTtl(), clock);
        gifts = new BoundedHistory<>(policy.giftCapacity(), policy.giftTtl(), clock);
    }

    public boolean admit(LiveEvent event) {
        var id = event.metadata().messageId();
        if (id.isEmpty()) {
            missingIds++;
            return true;
        }
        var domain = event instanceof DanmakuEvent ? DANMAKU : switch (((GiftEvent) event).kind()) {
            case NORMAL, BLIND_BOX -> GIFT;
            case SUPER_CHAT -> SUPER_CHAT;
            case GUARD -> GUARD;
            case INTERACTIVE -> INTERACTIVE;
        };
        return admit(new EventKey(domain, id.orElseThrow(), 0));
    }

    /** Explicit keys allow V2 items to share a reliable transaction ID. */
    public boolean admit(EventKey key) {
        if (key.domain() == DANMAKU) {
            if (chats.remember(key)) return true;
            duplicateDanmaku++;
        } else {
            if (gifts.remember(key)) return true;
            duplicateGifts++;
        }
        return false;
    }

    boolean settled(OrderKey order) {
        return gifts.contains(order.settlementKey());
    }

    public long duplicateDanmaku() { return duplicateDanmaku; }
    public long duplicateGifts() { return duplicateGifts; }
    public long missingIds() { return missingIds; }
    public long expired() { return chats.expired() + gifts.expired(); }
    public long evicted() { return chats.evicted() + gifts.evicted(); }

    public void clear() {
        chats.clear();
        gifts.clear();
    }
}
