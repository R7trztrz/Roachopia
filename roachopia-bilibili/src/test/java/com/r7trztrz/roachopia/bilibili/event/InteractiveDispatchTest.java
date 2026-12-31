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
 * Drives real decoded commands through a joined session, including replay and reconnect.
 *
 * @author Simon Tian
 */
class InteractiveDispatchTest {
    private final ScheduledExecutorService serial = Executors.newSingleThreadScheduledExecutor();
    private final AtomicLong now = new AtomicLong();
    private final CommandDispatcher dispatcher = new CommandDispatcher(serial, ReconciliationPolicy.DEFAULT,
            now::get, false);
    private final List<GiftEvent> events = new ArrayList<>();
    private final LiveSession session = new LiveSession(LivePlatform.BILIBILI,
            new CommandFixture(event -> events.add(assertInstanceOf(GiftEvent.class, event))));
    private final LiveSession.Attempt attempt = session.start();
    private Consumer<BilibiliCommand> route;

    InteractiveDispatchTest() {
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

    private void display(int id, long amount, int count) throws IOException {
        send("REVENUE_DISPLAY_EFFECT", """
                {"send_id":"%1$d","revenue_display_effect":[{"tid":"interactive_pay:%1$d",
                "danmaku":{"gift_num":1,"combo_num":%3$d,"total_num":1},
                "combo_bar":{"combo_id":"%1$d","gift_id":42,"gift_name":"test gift",
                "price":%2$d,"total_coin":%2$d,"real_single_price":%2$d,
                "is_blind_gift":0,"batch":0,"count":1,"gift_num":1}}]}
                """.formatted(id, amount, count));
    }

    private void receipt(int id, long amount) throws IOException {
        send("USER_TOAST_MSG_V2", """
                {"guard_info":{"guard_level":3},"pay_info":{"payflow_id":"%d","price":%d}}
                """.formatted(id, amount));
    }

    @Test
    void goingOfflineKeepsTheOriginalDeadlineAndAcceptsNewGifts() throws Exception {
        display(1, 100, 1);
        now.set(SECONDS.toNanos(2));
        send("PREPARING", "{}");
        assertEquals(LiveRoomStatus.OFFLINE, session.roomStatus().orElseThrow());
        assertTrue(events.isEmpty());
        send("SEND_GIFT", "{\"tid\":77,\"price\":200,\"num\":1,\"giftId\":42,\"coin_type\":\"gold\"}");
        assertEquals(1, events.size());
        assertEquals(1, dispatcher.reconciliation().pendingOrders());
        now.set(SECONDS.toNanos(3));
        display(1, 100, 1);
        assertEquals(List.of(GiftKind.NORMAL, GiftKind.INTERACTIVE), events.stream().map(GiftEvent::kind).toList());
        assertEquals(300, dispatcher.revenue().deliveredGold().longValueExact());
    }

    @Test
    void replayDoesNotExtendTheFirstDeadlineOrCreateGuardEchoes() throws Exception {
        display(1, 100, 1);
        now.set(SECONDS.toNanos(2));
        display(1, 100, 1);
        assertTrue(events.isEmpty());
        assertEquals(1, dispatcher.reconciliation().pendingOrders());
        now.set(SECONDS.toNanos(3));
        display(1, 100, 1);
        assertEquals(1, events.size());
        var gift = events.get(0);
        assertEquals(GiftKind.INTERACTIVE, gift.kind());
        assertTrue(gift.metadata().user().isAnonymous());
        assertTrue(gift.actualPaidAmount().isEmpty());
        assertEquals("42", gift.giftId());
        assertEquals(1, gift.quantity());
        assertEquals(100, dispatcher.revenue().deliveredGold().longValueExact());
        assertEquals(0, dispatcher.guards().displayEchoes());
        assertEquals(2, dispatcher.reconciliation().duplicateGifts());
    }

    @Test
    void ordinaryTidAloneCannotProveTheSamePayment() throws Exception {
        display(77, 100, 1);
        send("SEND_GIFT", "{\"tid\":77,\"price\":100,\"num\":1,\"giftId\":42,\"coin_type\":\"gold\"}");
        assertEquals(1, events.size());
        dispatcher.close();
        assertEquals(List.of(GiftKind.NORMAL, GiftKind.INTERACTIVE), events.stream().map(GiftEvent::kind).toList());
        assertEquals(200, dispatcher.revenue().deliveredGold().longValueExact());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(longs = {138000, 198000, 250000})
    void lateReceiptMovesClassificationExactlyOnceEvenAtEqualPrice(long value) throws Exception {
        display(777, 198000, 1);
        now.set(SECONDS.toNanos(3));
        receipt(777, value);
        receipt(777, value + 1);
        display(777, 198000, 1);
        assertEquals(1, events.size());
        assertEquals(GiftKind.INTERACTIVE, events.get(0).kind());
        var totals = dispatcher.revenue();
        assertEquals(198000, totals.deliveredGold().longValueExact());
        assertEquals(198000, totals.delivered().get(GiftKind.INTERACTIVE).longValueExact());
        assertEquals(0, totals.corrected().get(GiftKind.INTERACTIVE).signum());
        assertEquals(value, totals.corrected().get(GiftKind.GUARD).longValueExact());
        assertEquals(value, totals.correctedGold().longValueExact());
        assertEquals(1, dispatcher.reconciliation().lateReceipts());
        assertEquals(1, dispatcher.interactiveGifts().lateReclassifications());
        assertEquals(1, dispatcher.interactiveGifts().delivered());
        assertEquals(0, dispatcher.interactiveGifts().reclassified());
        assertEquals(1, dispatcher.guards().displayEchoes());
    }

    @Test
    void guardPurchaseTakesOverWithoutMovingDeadline() throws Exception {
        display(1, 100, 1);
        now.set(SECONDS.toNanos(2));
        send("GUARD_BUY", "{\"guard_level\":3,\"order_id\":\"1\",\"price\":198000}");
        display(1, 100, 1);
        now.set(SECONDS.toNanos(3));
        receipt(1, 138000);
        assertEquals(1, events.size());
        assertEquals(GiftKind.GUARD, events.get(0).kind());
        assertEquals(198000, events.get(0).totalValue());
        assertEquals(138000, dispatcher.revenue().correctedGold().longValueExact());
    }

    @Test
    void unsupportedDisplaysStayDiagnosticOnly() throws Exception {
        send("REVENUE_DISPLAY_EFFECT", "{\"revenue_display_effect\":[{},{}]}");
        send("REVENUE_DISPLAY_EFFECT", "{}");
        send("REVENUE_DISPLAY_EFFECT", "{\"revenue_display_effect\":[{}]}");
        var before = dispatcher.interactiveGifts();
        send("REVENUE_DISPLAY_EFFECT", """
                {"send_id":"77","revenue_display_effect":[{"tid":"interactive_pay:78"}]}
                """);
        assertEquals(3, before.notifications());
        assertEquals(1, before.invalidMessages());
        assertEquals(1, before.missingOrderIds());
        assertEquals(1, before.multipleEffects());
        assertEquals(1, dispatcher.interactiveGifts().identityConflicts());
        assertEquals(0, dispatcher.reconciliation().pendingOrders());
        assertTrue(events.isEmpty());
    }

    @Test
    void reconnectRetainsCandidatesAndOnlyOneOrderCanWin() throws Exception {
        display(9001, 999900, 1);
        display(9001, 999900, 1);
        display(9002, 888800, 2);
        display(777, 198000, 1);
        assertEquals(2, dispatcher.reconciliation().pendingOrders());
        var retry = attempt.retry().orElseThrow();
        retry.acknowledged("42", LiveRoomStatus.LIVE);
        route = dispatcher.bind(retry);
        receipt(777, 138000);
        display(777, 198000, 1);
        dispatcher.close();
        assertEquals(List.of(GiftKind.GUARD, GiftKind.INTERACTIVE), events.stream().map(GiftEvent::kind).toList());
        assertEquals(1137900, dispatcher.revenue().deliveredGold().longValueExact());
        var stats = dispatcher.interactiveGifts();
        assertEquals(5, stats.notifications());
        assertEquals(4, stats.recognized());
        assertEquals(1, stats.unsupportedCombos());
        assertEquals(1, stats.reclassified());
        assertEquals(1, stats.guardDisplays());
        assertEquals(1, stats.delivered());
        assertEquals(1, dispatcher.guards().displayEchoes());
    }
}
