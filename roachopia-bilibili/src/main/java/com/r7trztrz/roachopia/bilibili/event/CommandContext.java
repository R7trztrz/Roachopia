package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.OrderKey;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.SessionOrders;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.live.LiveSession;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;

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
    private final RevenueTracker revenue;

    CommandContext(LiveSession.Attempt attempt, SessionOrders orders, RevenueTracker revenue) {
        this.revenue = revenue;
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

    boolean updateRoomStatus(LiveRoomStatus status) {
        return attempt.updateRoomStatus(status);
    }

    void publish(LiveEvent event) {
        if (!attempt.accepts(event)) return;
        // Reserved orders use the settlement observer and bypass this immediate route.
        if (event instanceof GiftEvent gift) revenue.delivered(gift);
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
