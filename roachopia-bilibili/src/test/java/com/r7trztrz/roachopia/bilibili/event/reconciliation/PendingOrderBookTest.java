package com.r7trztrz.roachopia.bilibili.event.reconciliation;

import com.r7trztrz.roachopia.core.interaction.event.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Uses a frozen monotonic clock for boundary checks and an actual dispatcher
 * for the quiet-room case where no incoming notification triggers cleanup.
 *
 * @author Simon Tian
 */
class PendingOrderBookTest {
    private final ScheduledThreadPoolExecutor serial = new ScheduledThreadPoolExecutor(1);
    private final AtomicLong now = new AtomicLong();
    private final ReconciliationPolicy policy = limits(Duration.ofSeconds(3));
    private final EventDeduplicator history = new EventDeduplicator(policy, now::get);
    private final PendingOrderBook book = new PendingOrderBook(policy, now::get, serial, history);
    private final List<GiftEvent> events = new ArrayList<>();
    private final OrderKey a = new OrderKey("a");
    private final OrderKey b = new OrderKey("b");
    private final OrderKey c = new OrderKey("c");

    private static ReconciliationPolicy limits(Duration wait) {
        var ttl = Duration.ofMinutes(5);
        return new ReconciliationPolicy(2, ttl, 10, ttl, 2, wait, 1, ttl);
    }

    private static GiftEvent gift(long value) {
        var data = new LiveEventMetadata(LivePlatform.BILIBILI, "42", Optional.empty(),
                LiveUser.anonymous(), Instant.EPOCH, Instant.EPOCH);
        return new GiftEvent(data, "fixture", "gift", 1, value, GiftPaymentType.PAID);
    }

    @AfterEach
    void stop() {
        book.close();
        serial.shutdownNow();
    }

    @Test
    void enrichmentAndReplayDoNotMoveDeadlineAndLateReceiptCannotRepublish() {
        book.register(a, Optional.empty(), events::add);
        now.set(SECONDS.toNanos(2));
        book.register(a, Optional.of(gift(10)), events::add);
        book.register(a, Optional.of(gift(20)), events::add);
        book.register(b, Optional.empty(), events::add);
        assertEquals(1, serial.getQueue().size());
        now.set(SECONDS.toNanos(3));
        book.confirm(a, gift(30), events::add);
        assertEquals(List.of(gift(10)), events);
        assertEquals(1, book.timedOut());
        assertEquals(1, book.late());
        assertEquals(1, book.size());
    }

    @Test
    void receiptWinsInEitherOrderEvenAfterSmallAssociationHistoryEvicts() {
        book.register(a, Optional.of(gift(10)), events::add);
        book.confirm(a, gift(20), events::add);
        book.confirm(b, gift(30), events::add);
        book.register(b, Optional.of(gift(50)), events::add);
        book.confirm(a, gift(40), events::add);
        assertEquals(List.of(gift(20), gift(30)), events);
        assertEquals(2, book.confirmed());
        assertEquals(0, book.size());
    }

    @Test
    void overflowPrefersOldestConfirmableAndCloseFlushesOnce() {
        book.register(a, Optional.empty(), events::add);
        book.register(b, Optional.of(gift(10)), events::add);
        book.register(c, Optional.of(gift(20)), events::add);
        assertEquals(1, book.early());
        assertEquals(List.of(gift(10)), events);
        book.close();
        book.close();
        book.confirm(c, gift(99), events::add);
        assertEquals(List.of(gift(10), gift(20)), events);
        assertEquals(1, book.discarded());
    }

    @Test
    void overflowDropsOldestUnknownWithoutCreatingPaidEvent() {
        book.register(a, Optional.empty(), events::add);
        book.register(b, Optional.empty(), events::add);
        book.register(c, Optional.empty(), events::add);
        assertEquals(1, book.discarded());
        book.confirm(a, gift(1), events::add);
        book.confirm(b, gift(2), events::add);
        assertEquals(List.of(gift(2)), events);
    }

    private static GiftEvent candidate(GiftKind kind, long value) {
        return new GiftEvent(gift(1).metadata(), "fixture", "gift", 1, value, GiftPaymentType.PAID,
                kind, java.util.OptionalLong.empty());
    }

    @Test
    void strongerEvidenceKeepsTheFirstDeadlineAndDeliveryScope() {
        var display = candidate(GiftKind.INTERACTIVE, 500);
        var purchase = candidate(GiftKind.GUARD, 198000);
        book.register(a, Optional.of(display), events::add);
        now.set(SECONDS.toNanos(2));
        book.register(a, Optional.of(purchase), ignored -> fail("Changed delivery scope"));
        book.register(a, Optional.of(display), ignored -> fail("Downgrade"));
        assertEquals(purchase, book.fallback(a).orElseThrow());
        assertEquals(1, book.duplicates());
        assertEquals(1, serial.getQueue().size());
        now.set(SECONDS.toNanos(3));
        book.register(b, Optional.empty(), events::add);
        assertEquals(List.of(purchase), events);
        assertEquals(1, book.timedOut());
    }

    @Test
    void receiptCanConfirmDisplayImmediatelyAndNeverDowngradeGuard() {
        var display = candidate(GiftKind.INTERACTIVE, 198000);
        var guard = candidate(GiftKind.GUARD, 138000);
        book.register(a, Optional.of(display), events::add);
        book.confirm(a, guard, ignored -> fail("Changed delivery scope"));
        book.register(a, Optional.of(display), events::add);
        book.register(b, Optional.of(guard), events::add);
        book.confirm(b, display, events::add);
        assertEquals(Optional.of(guard), book.fallback(b));
        assertEquals(List.of(guard), events);
        assertEquals(1, book.confirmed());
    }

    @Test
    void onlyFirstLateConfirmationCanChangeStatistics() {
        var corrections = new ArrayList<Long>();
        var observer = new SettlementObserver() {
            @Override public void corrected(GiftKind kind, long difference) {
                corrections.add(difference);
            }
        };
        try (var observed = new PendingOrderBook(policy, now::get, serial, history, observer)) {
            observed.register(a, Optional.of(gift(198000)), events::add);
            now.set(SECONDS.toNanos(3));
            observed.confirm(a, gift(138000), events::add);
            observed.confirm(a, gift(138000), events::add);
            observed.confirm(a, gift(123000), events::add);
            observed.confirm(b, gift(400), events::add);
            observed.confirm(a, gift(200000), events::add);
            assertEquals(List.of(-60000L), corrections);
            assertEquals(List.of(gift(198000), gift(400)), events);
            assertEquals(1, observed.late());
            assertEquals(3, observed.duplicates());
        }
    }

    @Test
    void timerSettlesWithoutFurtherMessages() throws Exception {
        var result = new CompletableFuture<GiftEvent>();
        var shortPolicy = limits(Duration.ofMillis(30));
        var timed = new PendingOrderBook(shortPolicy, System::nanoTime, serial,
                new EventDeduplicator(shortPolicy, System::nanoTime));
        serial.execute(() -> timed.register(a, Optional.of(gift(42)), result::complete));
        assertEquals(gift(42), result.get(3, SECONDS));
        serial.submit(timed::close).get(3, SECONDS);
    }
}
