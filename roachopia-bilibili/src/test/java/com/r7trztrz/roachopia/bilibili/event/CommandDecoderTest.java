package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketOperation;
import com.r7trztrz.roachopia.bilibili.protocol.PacketVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.time.Instant;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies business envelopes and privacy limits with synthetic payloads.
 *
 * @author Simon Tian
 */
class CommandDecoderTest {
    private final java.util.concurrent.ScheduledExecutorService serial =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor();

    @org.junit.jupiter.api.AfterEach
    void stopDispatcher() {
        serial.shutdownNow();
    }

    @Test
    void freezesGiftBatchesAndRejectsMismatchedPayloads() {
        var items = new java.util.ArrayList<GiftItem>();
        var batch = new GiftBatch(com.r7trztrz.roachopia.core.interaction.event.LiveUser.anonymous(),
                java.util.Optional.empty(), java.util.Optional.empty(), items, 0);
        items.add(null);
        assertTrue(batch.items().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> batch.items().clear());
        assertThrows(IllegalArgumentException.class, () -> new BilibiliCommand(
                BilibiliCommand.Type.DANMAKU, "DANMU_MSG", Instant.EPOCH, batch));
    }

    private BilibiliCommand parse(String json) throws IOException {
        var wire = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, json.getBytes(UTF_8));
        return CommandDecoder.decode(PacketDecoder.decode(wire).get(0), Instant.EPOCH);
    }

    private void dispatch(CommandDispatcher commands, BilibiliCommand command) {
        CommandFixture.join(commands, ignored -> fail("Unexpected event")).accept(command);
    }

    @ParameterizedTest
    @CsvSource({"DANMU_MSG,DANMAKU", "SEND_GIFT,GIFT", "SEND_GIFT_V2,GIFT", "COMBO_SEND,COMBO",
            "SUPER_CHAT_MESSAGE,SUPER_CHAT", "SUPER_CHAT_MESSAGE_JPN,SUPER_CHAT",
            "SUPER_CHAT_MESSAGE_DELETE,SUPER_CHAT", "GUARD_BUY,GUARD", "USER_TOAST_MSG,GUARD",
            "USER_TOAST_MSG_V2,GUARD", "REVENUE_DISPLAY_EFFECT,INTERACTIVE", "LIVE,ROOM_STATUS",
            "PREPARING,ROOM_STATUS", "LOG_IN_NOTICE,NOTICE", "FUTURE_EVENT,UNKNOWN"})
    void identifiesFamiliesWithoutRetainingSuffixOrBody(String cmd, BilibiliCommand.Type type) throws Exception {
        var value = parse("{\"cmd\":\"" + cmd + ":private:1\",\"data\":\"private\"}");
        assertEquals(type, value.type());
        assertEquals(cmd, value.name());
        assertEquals(Instant.EPOCH, value.receivedAt());
        assertFalse(value.toString().contains("private"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{}", "{", "{\"cmd\":0}", "{\"cmd\":\" \"}",
            "{\"cmd\":\":123\"}", "{\"cmd\":\"LIVE\"} {}", "{\"cmd\":\"LIVE\",\"cmd\":\"LIVE\"}"})
    void isolatesMalformedEnvelopes(String json) throws Exception {
        assertEquals(BilibiliCommand.Type.MALFORMED, parse(json).type());
    }

    @Test
    void boundsUnknownNamesAndFreezesSnapshots() throws Exception {
        var commands = new CommandDispatcher(serial);
        for (int i = 0; i < 70; i++) dispatch(commands, parse("{\"cmd\":\"EVENT_" + i + "\"}"));
        var first = commands.snapshot();
        dispatch(commands, parse("{\"cmd\":\"EVENT_0\"}"));
        dispatch(commands, parse("{\"cmd\":\"private text\"}"));
        dispatch(commands, parse("{\"cmd\":\"" + "A".repeat(65) + "\"}"));
        dispatch(commands, parse("{"));
        dispatch(commands, parse("{\"cmd\":\"LIVE\"}"));
        var next = commands.snapshot();
        assertEquals(64, next.unknownNames().size());
        assertEquals(73, next.unknownCount());
        assertEquals(1L, first.unknownNames().get("EVENT_0"));
        assertEquals(2L, next.unknownNames().get("EVENT_0"));
        assertEquals(1, next.malformed());
        assertEquals(1L, next.recognized().get("LIVE"));
        assertFalse(next.toString().contains("private"));
        assertThrows(UnsupportedOperationException.class, () -> next.unknownNames().clear());
    }
}
