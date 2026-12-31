package com.r7trztrz.roachopia.bilibili.event;

import com.google.protobuf.CodedOutputStream;
import com.r7trztrz.roachopia.bilibili.protocol.*;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Executors;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Rebuilds the signed-in combo observation from sanitized fields, with no external fixture.
 *
 * @author Simon Tian
 */
class GiftComboRegressionTest {
    @Test
    void independentGiftsCountOnceDespiteInterleavedComboSummariesAndReplay() throws Exception {
        var serial = Executors.newSingleThreadScheduledExecutor();
        try (var dispatcher = new CommandDispatcher(serial)) {
            var delivered = new ArrayList<GiftEvent>();
            var route = CommandFixture.join(dispatcher, e -> delivered.add(assertInstanceOf(GiftEvent.class, e)));
            // Synthetic identifiers mirror the observed ordering, including the two interleaved groups.
            var notifications = List.of(
                    gift(105244, 2, 3, 1), gift(132579, 2, 4, 1), gift(132580, 2, 5, 1),
                    gift(132586, 2, 6, 1), gift(132588, 2, 7, 1), gift(133869, 2, 8, 1),
                    combo(139047, 2, 9, 10), gift(171548, 2, 11, 1), gift(196268, 2, 12, 10),
                    gift(227471, 2, 13, 1), gift(227472, 2, 14, 1), gift(227473, 2, 15, 1),
                    gift(227473, 2, 16, 1), gift(228728, 2, 17, 1), gift(228729, 18, 19, 1),
                    gift(230080, 18, 20, 1), gift(230081, 18, 21, 1), combo(233970, 2, 22, 23),
                    gift(233972, 18, 24, 1), gift(233972, 18, 25, 1), combo(239088, 18, 26, 27),
                    reward(267721));
            assertEquals(22, notifications.size());
            notifications.forEach(route);
            assertEquals(19L, dispatcher.snapshot().recognized().get("SEND_GIFT_V2"));
            assertEquals(3L, dispatcher.snapshot().recognized().get("COMBO_SEND"));
            assertEquals(19, delivered.size());
            assertEquals(19, delivered.stream().map(e -> e.metadata().messageId().orElseThrow()).distinct().count());
            assertEquals(28, delivered.stream().mapToLong(GiftEvent::quantity).sum());
            assertEquals(10, delivered.get(7).quantity());
            assertEquals(18, dispatcher.gifts().paid());
            assertEquals(1, dispatcher.blindBoxes().paid());
            assertEquals(7900, delivered.stream().mapToLong(GiftEvent::interactionValue).sum());
            var revenue = dispatcher.revenue();
            assertEquals(BigInteger.valueOf(2700), revenue.delivered().get(GiftKind.NORMAL));
            assertEquals(BigInteger.valueOf(5200), revenue.delivered().get(GiftKind.BLIND_BOX));
            assertEquals(BigInteger.valueOf(7900), revenue.deliveredGold());
            assertEquals(revenue.delivered(), revenue.corrected());
            notifications.forEach(route);
            assertEquals(19, dispatcher.reconciliation().duplicateGifts());
            assertEquals(19, delivered.size());
            assertEquals(revenue, dispatcher.revenue());
            assertEquals(6L, dispatcher.snapshot().recognized().get("COMBO_SEND"));
        } finally {
            serial.shutdownNow();
        }
    }

    private static BilibiliCommand combo(int time, int gift, int group, int batch) throws IOException {
        return packet(time, """
                {"cmd":"COMBO_SEND","data":{"uid":1,"gift_id":%d,"combo_id":"K%d","batch_combo_id":"K%d",
                "gift_num":0,"combo_num":5,"total_num":5,"batch_combo_num":5,"combo_total_coin":500,"coin_type":"gold"}}
                """.formatted(gift, group, batch));
    }

    private static BilibiliCommand gift(int time, int gift, int tid, int quantity) throws IOException {
        return entry(time, gift, tid, quantity, 100, 100L * quantity, false);
    }

    private static BilibiliCommand reward(int time) throws IOException {
        return entry(time, 28, 29, 1, 5200, 5000, true);
    }

    private static BilibiliCommand entry(int time, int gift, int tid, int quantity, long price,
                                         long total, boolean blind) throws IOException {
        var buffer = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(buffer);
        wire.writeUInt64(1, gift);
        wire.writeString(2, "G" + gift);
        wire.writeUInt64(3, quantity);
        wire.writeUInt64(5, price);
        wire.writeUInt64(7, total);
        wire.writeString(8, "gold");
        wire.writeString(9, "K" + tid);
        wire.flush();
        byte[] item = buffer.toByteArray();
        buffer.reset();
        wire.writeUInt64(1, 1);
        if (blind) wire.writeByteArray(9, new byte[0]);
        wire.writeByteArray(10, item);
        wire.flush();
        return packet(time, "{\"cmd\":\"SEND_GIFT_V2\",\"data\":{\"pb\":\""
                + Base64.getEncoder().encodeToString(buffer.toByteArray()) + "\"}}");
    }

    private static BilibiliCommand packet(int time, String json) throws IOException {
        var frame = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, json.getBytes(UTF_8));
        return CommandDecoder.decode(PacketDecoder.decode(frame).get(0), Instant.ofEpochMilli(time));
    }
}
