package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import com.r7trztrz.roachopia.core.interaction.event.*;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Uses a real serial dispatcher and an acknowledged session, without accessing
 * any platform or making a payment.
 *
 * @author Simon Tian
 */
@Timeout(8)
class SessionOrdersTest implements LiveClientListener {
    private final ScheduledThreadPoolExecutor serial = new ScheduledThreadPoolExecutor(1);
    private final LiveSession session = new LiveSession(LivePlatform.BILIBILI, this);
    private final BlockingQueue<LiveEvent> delivered = new LinkedBlockingQueue<>();
    private final OrderKey key = new OrderKey("fixture");
    private final SessionOrders orders = new SessionOrders(ReconciliationPolicy.DEFAULT, System::nanoTime, serial);

    private LiveSession.Attempt join() {
        var attempt = session.start();
        attempt.acknowledged("42", LiveRoomStatus.LIVE);
        return attempt;
    }

    private GiftEvent gift(String room, long amount) {
        var metadata = new LiveEventMetadata(LivePlatform.BILIBILI, room, Optional.empty(),
                LiveUser.anonymous(), Instant.EPOCH, Instant.EPOCH);
        return new GiftEvent(metadata, "test", "test", 1, amount, GiftPaymentType.PAID);
    }

    @AfterEach
    void shutdown() throws Exception {
        try {
            serial.submit(orders::close).get(3, SECONDS);
        } finally {
            serial.shutdownNow();
        }
    }

    @Test
    void timeoutWhileReconnectingSurvivesInvalidationOfOriginalAttempt() throws Exception {
        var ttl = Duration.ofMinutes(1);
        var policy = new ReconciliationPolicy(2, ttl, 2, ttl, 2, Duration.ofMillis(60), 2, ttl);
        var timed = new SessionOrders(policy, System::nanoTime, serial);
        var retry = serial.submit(() -> {
            var old = join();
            timed.register(old, key, Optional.of(gift("42", 10)));
            var next = old.retry().orElseThrow();
            old.accept(gift("42", 11));
            timed.confirm(old, key, gift("42", 12));
            return next;
        }).get(3, SECONDS);
        assertEquals(gift("42", 10), delivered.poll(3, SECONDS));
        assertEquals(ConnectionState.RECONNECTING, session.state());
        serial.submit(() -> {
            retry.acknowledged("42", LiveRoomStatus.LIVE);
            timed.confirm(retry, key, gift("42", 20));
            assertEquals(1, timed.snapshot().lateReceipts());
            assertEquals(1, timed.snapshot().timedOutOrders());
            timed.close();
        }).get(3, SECONDS);
        assertTrue(delivered.isEmpty());
    }

    @Test
    void disconnectFlushesEligibleOrdersAndStopsFurtherAdmission() throws Exception {
        serial.setRemoveOnCancelPolicy(true);
        serial.submit(() -> {
            var attempt = join();
            orders.register(attempt, key, Optional.of(gift("42", 10)));
            orders.register(attempt, new OrderKey("pending"), Optional.empty());
            assertEquals(2, orders.snapshot().pendingOrders());
            orders.close();
            session.beginDisconnect();
            session.disconnected();
            orders.confirm(attempt, key, gift("42", 100));
            assertEquals(0, orders.snapshot().pendingOrders());
            assertEquals(1, orders.snapshot().discardedOrders());
        }).get(3, SECONDS);
        assertEquals(gift("42", 10), delivered.remove());
        assertTrue(delivered.isEmpty());
        assertTrue(serial.getQueue().isEmpty());
    }

    @Test
    void settlementIsOneShotRoomBoundAndCannotOutliveSession() throws Exception {
        serial.submit(() -> {
            var attempt = join();
            var ticket = attempt.reserveSettlement();
            var unused = attempt.reserveSettlement();
            ticket.accept(gift("43", 1));
            ticket.accept(gift("42", 2));
            ticket.accept(gift("42", 3));
            session.beginDisconnect();
            unused.accept(gift("42", 4));
            assertThrows(IllegalStateException.class, attempt::reserveSettlement);
        }).get(3, SECONDS);
        assertEquals(gift("42", 2), delivered.remove());
        assertTrue(delivered.isEmpty());
    }

    @Test
    void invalidInputAndOverflowDoNotConsumeOrderIdentity() throws Exception {
        serial.submit(() -> {
            var attempt = join();
            assertTrue(orders.checkedTotal(Long.MAX_VALUE, 2).isEmpty());
            orders.confirm(attempt, key, gift("43", 42));
            orders.confirm(attempt, key, gift("42", orders.checkedTotal(10, 2).orElseThrow()));
            assertEquals(1, orders.snapshot().amountOverflows());
            assertEquals(1, orders.snapshot().confirmedOrders());
        }).get(3, SECONDS);
        assertEquals(gift("42", 20), delivered.remove());
        assertTrue(delivered.isEmpty());
    }

    @Override
    public void onStateChanged(UUID id, ConnectionState state) {}

    @Override
    public void onRoomStatus(UUID id, String room, LiveRoomStatus status) {}

    @Override
    public void onEvent(UUID id, LiveEvent event) {
        delivered.add(event);
    }

    @Override
    public void onFailure(UUID id, LiveConnectionException.Reason reason) {
        fail(reason.name());
    }
}
