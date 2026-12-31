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
    void verifiedReceiptCanTakeOverAnInteractiveCandidateAfterRetry() {
        var serial = Executors.newSingleThreadScheduledExecutor();
        var events = new ArrayList<LiveEvent>();
        var session = new LiveSession(LivePlatform.BILIBILI, new CommandFixture(events::add));
        var policy = ReconciliationPolicy.DEFAULT;
        var guards = new GuardMapper(false, policy, System::nanoTime);
        var revenue = new RevenueTracker(guards);
        try (var orders = new SessionOrders(policy, System::nanoTime, serial, revenue)) {
            var attempt = session.start();
            attempt.acknowledged("42", LiveRoomStatus.LIVE);
            var original = new CommandContext(attempt, orders, revenue);
            var key = new OrderKey("777");
            var meta = new LiveEventMetadata(LivePlatform.BILIBILI, "42", Optional.of("777"),
                    LiveUser.anonymous(), Instant.EPOCH, Instant.EPOCH);
            var display = new GiftEvent(meta, "1", "display", 1, 198000, GiftPaymentType.PAID,
                    GiftKind.INTERACTIVE, java.util.OptionalLong.empty());
            original.register(key, Optional.of(display));
            var retry = attempt.retry().orElseThrow();
            retry.acknowledged("42", LiveRoomStatus.LIVE);
            var current = new CommandContext(retry, orders, revenue);
            var receipt = new GuardPayload(GuardPayload.Source.RECEIPT_V2, Optional.of("777"),
                    LiveUser.anonymous(), GuardLevel.CAPTAIN, Optional.empty(), 1, Optional.empty(),
                    java.util.OptionalLong.empty(), 138000);
            var message = new BilibiliCommand(BilibiliCommand.Type.GUARD, "USER_TOAST_MSG_V2", Instant.EPOCH, receipt);
            guards.accept(message, current);
            guards.accept(message, current);
            assertEquals(1, events.size());
            var gift = assertInstanceOf(GiftEvent.class, events.get(0));
            assertEquals(GiftKind.GUARD, gift.kind());
            assertEquals(138000, gift.totalValue());
            assertEquals(138000, revenue.snapshot().deliveredGold().longValueExact());
            assertEquals(0, orders.snapshot().pendingOrders());
        } finally {
            guards.close();
            serial.shutdownNow();
        }
    }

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
