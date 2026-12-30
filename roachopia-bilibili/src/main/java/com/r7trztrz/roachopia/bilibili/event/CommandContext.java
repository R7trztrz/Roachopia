package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.OrderKey;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.SessionOrders;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.live.LiveSession;

import java.util.Optional;

/**
 * Attempt-bound delivery on the serial dispatcher. Only reserved orders survive retries.
 *
 * @author Simon Tian
 */
final class CommandContext {
    private final LiveSession.Attempt attempt;
    private final SessionOrders orders;
    private final String roomId;

    CommandContext(LiveSession.Attempt attempt, SessionOrders orders) {
        this.attempt = attempt;
        this.orders = orders;
        roomId = attempt.joinedRoomId();
    }

    String roomId() {
        return roomId;
    }

    boolean active() {
        return attempt.isJoined();
    }

    void publish(LiveEvent event) {
        attempt.accept(event);
    }

    Optional<GiftEvent> fallback(OrderKey key) {
        return orders.fallback(key);
    }

    void register(OrderKey key, Optional<GiftEvent> fallback) {
        orders.register(attempt, key, fallback);
    }

    void confirm(OrderKey key, GiftEvent receipt) {
        orders.confirm(attempt, key, receipt);
    }
}
