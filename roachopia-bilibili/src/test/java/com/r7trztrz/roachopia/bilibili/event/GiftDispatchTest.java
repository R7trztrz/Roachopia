package com.r7trztrz.roachopia.bilibili.event;

import com.google.protobuf.CodedOutputStream;
import com.r7trztrz.roachopia.bilibili.protocol.*;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the full route from a synthetic wire packet to the listener.
 *
 * @author Simon Tian
 */
class GiftDispatchTest {
    private final ScheduledExecutorService serial = Executors.newSingleThreadScheduledExecutor();
    private final CommandDispatcher dispatcher = new CommandDispatcher(serial);
    private final List<GiftEvent> events = new ArrayList<>();
    private final java.util.function.Consumer<BilibiliCommand> route =
            CommandFixture.join(dispatcher, event -> events.add((GiftEvent) event));

    @AfterEach
    void close() {
        dispatcher.close();
        serial.shutdownNow();
    }

    private void send(String name, String data) throws IOException {
        String json = "{\"cmd\":\"" + name + "\",\"data\":" + data + "}";
        var wire = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, json.getBytes(UTF_8));
        var command = CommandDecoder.decode(PacketDecoder.decode(wire).get(0), Instant.EPOCH);
        route.accept(command);
    }

    private void gold(String fields) throws IOException {
        send("SEND_GIFT", "{\"num\":2,\"coin_type\":\"gold\"," + fields + "}");
    }

    @Test
    void admitsFirstConfirmationAndNeverRepricesIt() throws Exception {
        for (long price : new long[]{0, 0, 1000, 1000, 2000}) {
            gold("\"tid\":\"same\",\"total_coin\":1200,\"price\":" + price);
        }
        assertEquals(2, events.size());
        assertEquals(UNKNOWN, events.get(0).paymentType());
        var paid = events.get(1);
        assertEquals(PAID, paid.paymentType());
        assertEquals(2000, paid.interactionValue());
        assertTrue(paid.actualPaidAmount().isEmpty());
        assertEquals("unknown", paid.giftId());
        assertFalse(paid.giftName().isBlank());
        assertEquals(3, dispatcher.reconciliation().duplicateGifts());
        assertEquals(1, dispatcher.gifts().amountConflicts());
        assertEquals(1, dispatcher.gifts().unknown());
        assertEquals(1, dispatcher.gifts().paid());
    }

    @Test
    void rejectsOverflowBeforeAdmissionAndExcludesCombo() throws Exception {
        gold("\"tid\":1,\"price\":" + Long.MAX_VALUE);
        gold("\"tid\":1,\"total_coin\":120");
        send("COMBO_SEND", "{}");
        assertEquals(1, events.size());
        assertEquals(120, events.get(0).interactionValue());
        assertEquals(1, dispatcher.reconciliation().amountOverflows());
    }

    @Test
    void keepsFreeAndUnconfirmedEventsAndDoesNotGuessMissingIds() throws Exception {
        send("SEND_GIFT", "{\"num\":1,\"coin_type\":\"silver\",\"price\":50}");
        send("SEND_GIFT", "{\"num\":1,\"price\":50}");
        gold("\"price\":0");
        gold("\"price\":1");
        gold("\"price\":1");
        assertEquals(List.of(FREE, UNKNOWN, FREE, PAID, PAID),
                events.stream().map(GiftEvent::paymentType).toList());
        assertEquals(4, events.stream().mapToLong(GiftEvent::interactionValue).sum());
        assertEquals(5, dispatcher.reconciliation().missingMessageIds());
    }

    @Test
    void separatesBrokenFramesFromBadItemsAndFreezesDiagnostics() throws Exception {
        send("SEND_GIFT_V2", "{}");
        var before = dispatcher.gifts();
        gold("\"price\":-1");
        gold("\"price\":100");
        assertEquals(1, before.v2DecodeFailures());
        assertEquals(0, before.v1Notifications());
        assertEquals(2, dispatcher.gifts().v1Notifications());
        assertEquals(1, dispatcher.gifts().invalidItems());
        assertEquals(1, dispatcher.gifts().missingIds());
        assertEquals(1, dispatcher.gifts().timestampFallbacks());
    }

    @Test
    void onlyAnOpenedRewardCanConfirmAnUnknownBox() throws Exception {
        gold("\"tid\":1,\"blind_gift\":{},\"total_coin\":10000");
        gold("\"tid\":1,\"total_coin\":10000");
        gold("\"tid\":1,\"price\":5000");
        gold("\"tid\":1,\"blind_gift\":{},\"price\":120");
        gold("\"tid\":1,\"blind_gift\":{},\"price\":120");
        assertEquals(List.of(UNKNOWN, PAID), events.stream().map(GiftEvent::paymentType).toList());
        assertEquals(240, events.get(1).interactionValue());
        assertTrue(events.stream().allMatch(event -> event.blindBox().isPresent()));
        assertEquals(3, dispatcher.reconciliation().duplicateGifts());
    }

    @Test
    void zeroAndMissingRewardPricesDifferAndOverflowDoesNotReserveIdentity() throws Exception {
        gold("\"blind_gift\":{},\"price\":0,\"total_coin\":10000");
        gold("\"blind_gift\":{},\"tid\":1,\"price\":" + Long.MAX_VALUE);
        gold("\"blind_gift\":{},\"tid\":1,\"price\":1");
        send("SEND_GIFT_V2", boxes(reward("missing", 2, null, 10000)));
        assertEquals(List.of(FREE, PAID, UNKNOWN), events.stream().map(GiftEvent::paymentType).toList());
        var stats = dispatcher.blindBoxes();
        assertEquals(4, stats.batches());
        assertEquals(3, stats.missingBoxMetadata());
        assertEquals(1, stats.invalidItems());
        assertEquals(1, stats.missingRewardPrices());
        assertEquals(1, stats.free());
        assertEquals(1, stats.unknown());
        assertEquals(1, stats.paid());
        assertEquals(2, events.stream().mapToLong(GiftEvent::interactionValue).sum());
        assertEquals(1, dispatcher.reconciliation().amountOverflows());
    }

    @Test
    void valuesOpenedRewardsAndRejectsBatchReplay() throws Exception {
        send("SEND_GIFT", """
                {"giftId":35311,"num":3,"price":2500,"coin_type":"gold","tid":"box-v1","total_coin":15000,
                 "blind_gift":{"original_gift_name":"Box","original_gift_price":5000}}
                """);
        String batch = boxes(reward("blind-1", 1, 2500L, 2500), reward("blind-2", 8, 5200L, 40000),
                reward("blind-3", 1, 1500L, 1500));
        send("SEND_GIFT_V2", batch);
        send("SEND_GIFT_V2", batch);
        assertEquals(4, events.size());
        assertEquals(13, events.stream().mapToLong(GiftEvent::quantity).sum());
        assertEquals(3, dispatcher.blindBoxes().batches());
        assertEquals(7, dispatcher.blindBoxes().items());
        assertEquals(4, dispatcher.blindBoxes().paid());
        assertEquals(0, dispatcher.gifts().paid());
        assertEquals(53100, events.stream().mapToLong(GiftEvent::interactionValue).sum());
        assertEquals(3, dispatcher.reconciliation().duplicateGifts());
        for (var gift : events) {
            assertEquals(com.r7trztrz.roachopia.core.interaction.event.GiftKind.BLIND_BOX, gift.kind());
            assertTrue(gift.actualPaidAmount().isEmpty());
            assertEquals(5000, gift.blindBox().orElseThrow().unitPrice().orElseThrow());
        }
    }

    private static String boxes(byte[]... entries) throws IOException {
        var buffer = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(buffer);
        wire.writeString(3, "Box");
        wire.writeUInt64(6, 5000);
        wire.flush();
        byte[] box = buffer.toByteArray();
        buffer.reset();
        wire.writeByteArray(9, box);
        wire.flush();
        buffer.write(GiftV2DecoderTest.batch(entries));
        return "{\"pb\":\"" + Base64.getEncoder().encodeToString(buffer.toByteArray()) + "\"}";
    }

    private static byte[] reward(String tid, long quantity, Long price, long total) throws IOException {
        var buffer = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(buffer);
        wire.writeUInt64(3, quantity);
        if (price != null) wire.writeUInt64(5, price);
        wire.writeUInt64(7, total);
        wire.writeString(8, "gold");
        wire.writeString(9, tid);
        wire.flush();
        return buffer.toByteArray();
    }

    @Test
    void replaysByOriginalPositionWithinProtocolOnly() throws Exception {
        var out = new ByteArrayOutputStream();
        var item = CodedOutputStream.newInstance(out);
        item.writeUInt64(1, 23);
        item.writeString(2, "Gift");
        item.writeUInt64(3, 2);
        item.writeUInt64(5, 100);
        item.writeUInt64(7, 150);
        item.writeString(8, "gold");
        item.writeString(9, "same");
        item.flush();
        byte[] entry = out.toByteArray();
        var batch = GiftV2DecoderTest.batch(entry, new byte[]{0}, entry);
        String data = "{\"pb\":\"" + Base64.getEncoder().encodeToString(batch) + "\"}";
        send("SEND_GIFT_V2", data);
        send("SEND_GIFT_V2", data);
        gold("\"tid\":\"same\",\"price\":100");
        assertEquals(3, events.size());
        assertEquals(600, events.stream().mapToLong(GiftEvent::interactionValue).sum());
        assertEquals(3, events.stream().map(e -> e.metadata().messageId()).distinct().count());
        assertTrue(events.get(1).metadata().messageId().orElseThrow().endsWith(":2"));
        assertEquals(2, dispatcher.reconciliation().duplicateGifts());
    }
}
