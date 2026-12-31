package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.event.reconciliation.ReconciliationPolicy;
import com.r7trztrz.roachopia.bilibili.protocol.*;
import com.r7trztrz.roachopia.core.interaction.event.*;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks real command routing with synthetic payments and a controllable monotonic clock.
 *
 * @author Simon Tian
 */
class GuardDispatchTest {
    private static final String BUY = "GUARD_BUY";
    private static final String V1 = "USER_TOAST_MSG";
    private static final String V2 = "USER_TOAST_MSG_V2";
    private final ScheduledExecutorService serial = Executors.newSingleThreadScheduledExecutor();
    private final AtomicLong now = new AtomicLong();
    private final CommandDispatcher dispatcher = new CommandDispatcher(serial, ReconciliationPolicy.DEFAULT,
            now::get, true);
    private final List<GiftEvent> events = new ArrayList<>();
    private final LiveSession session = new LiveSession(LivePlatform.BILIBILI,
            new CommandFixture(event -> events.add(assertInstanceOf(GiftEvent.class, event))));
    private final LiveSession.Attempt attempt = session.start();
    private Consumer<BilibiliCommand> route;

    GuardDispatchTest() {
        attempt.acknowledged("42", LiveRoomStatus.LIVE);
        route = dispatcher.bind(attempt);
    }

    @AfterEach
    void stop() {
        dispatcher.close();
        serial.shutdownNow();
    }

    private void send(String name, String data) throws IOException {
        var json = "{\"cmd\":\"" + name + "\",\"data\":" + data + "}";
        var wire = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, json.getBytes(UTF_8));
        route.accept(CommandDecoder.decode(PacketDecoder.decode(wire).get(0), Instant.EPOCH));
    }

    private void buy(String id, int num) throws IOException {
        send(BUY, """
                {"uid":42,"guard_level":3,"start_time":100,"num":%d,"price":198000,"order_id":"%s"}
                """.formatted(num, id));
    }

    private void receipt(String id, int num, long value) throws IOException {
        send(V2, """
                {"guard_info":{"guard_level":3,"start_time":100},
                "pay_info":{"payflow_id":"%s","num":%d,"price":%d,"unit":"month"}}
                """.formatted(id, num, value));
    }

    @Test
    void confirmsDiscountAndMultiMonthOrdersOnceAcrossRetries() throws Exception {
        buy("first", 1);
        buy("first", 1);
        var next = attempt.retry().orElseThrow();
        receipt("first", 1, 111);
        next.acknowledged("42", LiveRoomStatus.LIVE);
        route = dispatcher.bind(next);
        receipt("first", 1, 138000);
        receipt("first", 1, 138000);
        buy("year", 12);
        receipt("year", 12, 2016000);
        assertEquals(2, events.size());
        assertEquals(2154000, events.stream().mapToLong(GiftEvent::interactionValue).sum());
        assertEquals(198000, events.get(0).guard().orElseThrow().listedUnitPrice().orElseThrow());
        assertEquals(GuardSettlement.CONFIRMED, events.get(0).guard().orElseThrow().settlement());
        assertEquals(12, events.get(1).quantity());
        assertEquals("month", events.get(1).guard().orElseThrow().unit().orElseThrow());
        assertTrue(events.get(0).actualPaidAmount().isEmpty());
        assertEquals("uid:42", events.get(0).metadata().user().id().orElseThrow());
        assertEquals(0, dispatcher.reconciliation().pendingOrders());
    }

    @Test
    void receiptFirstAndMissingIdentifiersCannotCauseFallbackDuplicates() throws Exception {
        send(V1, "{\"payflow_id\":77,\"guard_level\":3,\"price\":138000,\"num\":2}");
        buy("77", 2);
        receipt("77", 2, 276000);
        buy("", 1);
        receipt("", 1, 100);
        send(V1, "{\"uid\":42,\"start_time\":100,\"guard_level\":3,\"price\":100,\"payflow_id\":\"ok\"}");
        dispatcher.close();
        assertEquals(2, events.size());
        assertEquals(276000, events.get(0).totalValue());
        assertTrue(events.get(0).metadata().user().isAnonymous());
        assertEquals(100, events.get(1).totalValue());
        assertEquals(2, dispatcher.guards().missingOrderIds());
        assertEquals(1, dispatcher.guards().ambiguousNotifications());
        assertEquals(1, dispatcher.guards().potentialMatches());
    }

    @Test
    void zeroAndDuplicateNotificationsDoNotRestartTheWindow() throws Exception {
        buy("a", 1);
        now.set(SECONDS.toNanos(2));
        receipt("a", 1, 0);
        buy("a", 1);
        assertTrue(events.isEmpty());
        now.set(SECONDS.toNanos(3));
        receipt("a", 1, 138000);
        receipt("a", 1, 138000);
        assertEquals(1, events.size());
        assertEquals(198000, events.get(0).totalValue());
        assertEquals(GuardSettlement.FALLBACK, events.get(0).guard().orElseThrow().settlement());
        assertEquals(1, dispatcher.reconciliation().lateReceipts());
        var stats = dispatcher.guards();
        assertEquals(1, stats.invalidMessages());
        assertEquals(1, stats.fallbacks());
        assertEquals(1, stats.lateCorrections());
        assertEquals(198000, stats.deliveredGold().longValueExact());
        assertEquals(138000, stats.correctedGold().longValueExact());
        assertEquals(198000, dispatcher.revenue().deliveredGold().longValueExact());
        assertEquals(138000, dispatcher.revenue().correctedGold().longValueExact());
    }

    @Test
    void countsOnlyVerifiedDisplayReferencesAndNeverFiltersByName() throws Exception {
        buy("123", 1);
        send("REVENUE_DISPLAY_EFFECT", """
                {"send_id":"123","revenue_display_effect":[{"tid":"interactive_pay:123"}]}
                """);
        send("REVENUE_DISPLAY_EFFECT", """
                {"send_id":"123","revenue_display_effect":[{"tid":"interactive_pay:999"}]}
                """);
        send("SEND_GIFT", """
                {"uid":42,"giftName":"CAPTAIN","num":1,"price":198000,"coin_type":"gold","tid":"other"}
                """);
        receipt("123", 1, 138000);
        assertEquals(List.of(GiftKind.NORMAL, GiftKind.GUARD), events.stream().map(GiftEvent::kind).toList());
        assertEquals(1, dispatcher.guards().displayEchoes());
    }

    @Test
    void separatesTierCountsAndRetainsTheDeliveredSnapshot() throws Exception {
        send(V1, "{\"guard_level\":1,\"payflow_id\":\"one\",\"price\":100}");
        var before = dispatcher.guards();
        send(V1, "{\"guard_level\":2,\"payflow_id\":\"two\",\"price\":200}");
        receipt("three", 1, 300);
        assertEquals(1, before.delivered());
        var snapshot = dispatcher.guards();
        assertEquals(3, snapshot.confirmed());
        assertEquals(1, snapshot.captains());
        assertEquals(1, snapshot.admirals());
        assertEquals(1, snapshot.governors());
        assertEquals(600, snapshot.correctedGold().longValueExact());
        assertEquals(snapshot.correctedGold(), snapshot.deliveredGold());
        assertFalse(snapshot.toString().contains("three"));
    }

    @Test
    void mismatchedLateTierCannotConsumeTheOnlyCorrection() throws Exception {
        buy("first", 1);
        now.set(SECONDS.toNanos(3));
        buy("second", 1);
        send(V1, "{\"guard_level\":1,\"price\":500,\"payflow_id\":\"first\"}");
        assertEquals(198000, dispatcher.guards().correctedGold().longValueExact());
        assertEquals(1, dispatcher.guards().ambiguousNotifications());
        receipt("first", 1, 138000);
        assertEquals(138000, dispatcher.guards().correctedGold().longValueExact());
        assertEquals(1, dispatcher.guards().lateCorrections());
        assertEquals(1, events.size());
    }

    @Test
    void disconnectFlushesOnlyValidFallbacksAndCannotRedirectThem() throws Exception {
        buy("a", 2);
        send(V1, "{\"guard_level\":2,\"price\":1,\"payflow_id\":\"a\"}");
        assertTrue(events.isEmpty());
        dispatcher.close();
        session.beginDisconnect();
        receipt("a", 2, 123);
        assertEquals(1, events.size());
        assertEquals(396000, events.get(0).totalValue());
        assertEquals("42", events.get(0).metadata().roomId());
    }
}
