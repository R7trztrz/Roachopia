package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketOperation;
import com.r7trztrz.roachopia.bilibili.protocol.PacketVersion;
import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the worker-to-session boundary using only invented chat data.
 *
 * @author Simon Tian
 */
class DanmakuParserTest {
    private final java.util.concurrent.ScheduledExecutorService serial =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor();

    @org.junit.jupiter.api.AfterEach
    void stopDispatcher() {
        serial.shutdownNow();
    }

    private static final Instant RECEIVED = Instant.parse("2026-01-02T03:04:05Z");
    private final CommandDispatcher dispatcher = new CommandDispatcher(serial);
    private final List<LiveEvent> events = new ArrayList<>();
    private final java.util.function.Consumer<BilibiliCommand> route =
            CommandFixture.join(dispatcher, events::add);

    private BilibiliCommand send(String info) throws IOException {
        String json = "{\"cmd\":\"DANMU_MSG:4:0\",\"info\":" + info + "}";
        var wire = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, json.getBytes(UTF_8));
        var command = CommandDecoder.decode(PacketDecoder.decode(wire).get(0), RECEIVED);
        route.accept(command);
        return command;
    }

    @Test
    void preservesExactTextIdentityAndIndependentTimesWithoutLoggingThem() throws Exception {
        var command = send("[[0,0,0,0,1700000000123],\"  test 你好 🎉  \",[12345,\"Alice\"]]");
        var event = assertInstanceOf(DanmakuEvent.class, events.get(0));
        assertEquals("  test 你好 🎉  ", event.content());
        var meta = event.metadata();
        assertEquals("42", meta.roomId());
        assertEquals(LivePlatform.BILIBILI, meta.platform());
        assertEquals("uid:12345", meta.user().id().orElseThrow());
        assertEquals("Alice", meta.user().name().orElseThrow());
        assertEquals(RECEIVED, meta.receivedAt());
        assertEquals(Instant.ofEpochMilli(1700000000123L), meta.occurredAt());
        assertTrue(meta.messageId().isEmpty());
        assertEquals(0, dispatcher.snapshot().timestampFallbacks());
        String diagnostics = command.toString() + event + dispatcher.snapshot();
        for (String secret : List.of("test 你好", "Alice", "12345")) assertFalse(diagnostics.contains(secret));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",null", ",[]", ",[0,\"secret\"]", ",[-1,\"secret\"]",
            ",[\"12\",\"secret\"]", ",[9223372036854775808,\"secret\"]", ",[true]"})
    void unknownIdentityPreservesTextAndDropsName(String sender) throws Exception {
        send("[[],\"hello\"" + sender + "]");
        var event = assertInstanceOf(DanmakuEvent.class, events.get(0));
        assertEquals("hello", event.content());
        assertTrue(event.metadata().user().isAnonymous());
        assertTrue(event.metadata().user().name().isEmpty());
        assertEquals(1, dispatcher.snapshot().anonymousDanmaku());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "[[]]", "[[],null]", "[[],{}]", "[[],1]", "[[],\"  \"]"})
    void invalidTextIsNotAnEnvelopeFailure(String info) throws Exception {
        send(info);
        assertTrue(events.isEmpty());
        assertEquals(1, dispatcher.snapshot().invalidDanmaku());
        assertEquals(0, dispatcher.snapshot().malformed());
        assertEquals(0, dispatcher.snapshot().timestampFallbacks());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "-1", "0", "1700000000", "1.5", "\"bad\"", "9223372036854775807"})
    void invalidTimestampUsesReceptionTime(String timestamp) throws Exception {
        send("[[0,0,0,0," + timestamp + "],\"hello\",[55,\"A***\"]]");
        var meta = events.get(0).metadata();
        assertEquals(RECEIVED, meta.occurredAt());
        assertTrue(meta.user().name().isEmpty());
        assertFalse(meta.user().isAnonymous());
        assertEquals(1, dispatcher.snapshot().timestampFallbacks());
    }

    @Test
    void identicalAnonymousMessagesAreSeparateWithoutVerifiedIds() throws Exception {
        send("[[],\"hello\"]");
        send("[[],\"hello\"]");
        assertEquals(2, events.size());
        assertEquals(2, dispatcher.snapshot().danmakuEvents());
        assertEquals(2, dispatcher.snapshot().timestampFallbacks());
    }
}
