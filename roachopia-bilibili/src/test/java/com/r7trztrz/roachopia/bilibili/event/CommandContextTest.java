package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.*;
import com.r7trztrz.roachopia.core.interaction.event.*;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks attempt invalidation before both immediate and deferred delivery.
 *
 * @author Simon Tian
 */
class CommandContextTest {
    @Test
    void onlyReservedOrdersCrossARetry() {
        var serial = Executors.newSingleThreadScheduledExecutor();
        var events = new ArrayList<LiveEvent>();
        var session = new LiveSession(LivePlatform.BILIBILI, new CommandFixture(events::add));
        try (var orders = new SessionOrders(ReconciliationPolicy.DEFAULT, System::nanoTime, serial);
             var dispatcher = new CommandDispatcher(serial)) {
            var attempt = session.start();
            assertThrows(IllegalStateException.class, () -> dispatcher.bind(attempt));
            attempt.acknowledged("42", LiveRoomStatus.LIVE);
            var revenue = new RevenueTracker(SettlementObserver.NONE);
            var original = new CommandContext(attempt, orders, revenue);
            var route = dispatcher.bind(attempt);
            var key = new OrderKey("one");
            var meta = new LiveEventMetadata(LivePlatform.BILIBILI, "42", Optional.empty(),
                    LiveUser.anonymous(), Instant.EPOCH, Instant.EPOCH);
            var gift = new GiftEvent(meta, "1", "test", 1, 100, GiftPaymentType.PAID);
            original.register(key, Optional.empty());
            var next = attempt.retry().orElseThrow();
            next.acknowledged("42", LiveRoomStatus.LIVE);
            original.publish(gift);
            original.confirm(key, gift);
            original.register(new OrderKey("two"), Optional.of(gift));
            route.accept(new BilibiliCommand(BilibiliCommand.Type.NOTICE, "LOG_IN_NOTICE",
                    Instant.EPOCH, CommandPayload.Empty.INSTANCE));
            assertTrue(dispatcher.snapshot().recognized().isEmpty());
            assertEquals(1, orders.snapshot().pendingOrders());
            assertTrue(events.isEmpty());
            var current = new CommandContext(next, orders, revenue);
            current.confirm(key, gift);
            current.confirm(key, gift);
            assertEquals(List.of(gift), events);
        } finally {
            serial.shutdownNow();
        }
    }
}
