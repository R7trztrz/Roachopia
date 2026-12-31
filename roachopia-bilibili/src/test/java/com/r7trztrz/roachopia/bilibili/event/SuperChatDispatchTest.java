package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.bilibili.protocol.*;
import com.r7trztrz.roachopia.core.interaction.InteractionRules;
import com.r7trztrz.roachopia.core.interaction.InteractionSystem;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftKind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises wire decoding, identity, delivery and threshold accounting together.
 *
 * @author Simon Tian
 */
class SuperChatDispatchTest {
    private static final String STANDARD = "SUPER_CHAT_MESSAGE";
    private static final String JAPANESE = "SUPER_CHAT_MESSAGE_JPN";
    private static final String DELETE = "SUPER_CHAT_MESSAGE_DELETE";
    private final ScheduledExecutorService serial = Executors.newSingleThreadScheduledExecutor();
    private final CommandDispatcher dispatcher = new CommandDispatcher(serial);
    private final List<GiftEvent> events = new ArrayList<>();
    private final java.util.function.Consumer<BilibiliCommand> route =
            CommandFixture.join(dispatcher, event -> events.add(assertInstanceOf(GiftEvent.class, event)));

    @AfterEach
    void stop() {
        dispatcher.close();
        serial.shutdownNow();
    }

    private void send(String command, String data) throws IOException {
        String json = "{\"cmd\":\"" + command + "\",\"data\":" + data + "}";
        var wire = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, json.getBytes(UTF_8));
        var parsed = CommandDecoder.decode(PacketDecoder.decode(wire).get(0), Instant.EPOCH);
        assertFalse(parsed.toString().contains("private"));
        route.accept(parsed);
    }

    @Test
    void countsBothLanguageOrdersOnceWithoutReversingDeletions() throws IOException {
        send(STANDARD, "{\"id\":77,\"price\":30,\"message\":\"private\"}");
        send(JAPANESE, "{\"id\":\"77\",\"price\":30}");
        send(DELETE, "{\"ids\":[77]}");
        send(JAPANESE, "{\"id\":78,\"price\":50}");
        send(STANDARD, "{\"id\":78,\"price\":50}");
        assertEquals(2, events.size());
        assertEquals(80000, events.stream().mapToLong(GiftEvent::interactionValue).sum());
        assertEquals("private", events.get(0).superChat().orElseThrow().message().orElseThrow());
        assertEquals(2, dispatcher.reconciliation().duplicateGifts());
        assertEquals(0, dispatcher.snapshot().danmakuEvents());
        var stats = dispatcher.superChats();
        assertEquals(2, stats.standardMessages());
        assertEquals(2, stats.japaneseMessages());
        assertEquals(1, stats.deleteNotifications());
        assertEquals(2, stats.delivered());
        assertEquals(1, stats.missingMessages());
        assertEquals(2, stats.anonymous());
        assertEquals(2, stats.timestampFallbacks());
        assertFalse(stats.toString().contains("private"));
        for (var event : events) {
            assertEquals(1, event.quantity());
            assertEquals(GiftKind.SUPER_CHAT, event.kind());
            assertTrue(event.actualPaidAmount().isEmpty());
            assertFalse(event.toString().contains("private"));
        }
    }

    @Test
    void deletionAndBadAmountsNeverReserveOrReleaseAnId() throws IOException {
        send(DELETE, "{\"ids\":[77]}");
        send(STANDARD, "{\"id\":77}");
        send(STANDARD, "{\"id\":77,\"price\":" + Long.MAX_VALUE + "}");
        send(STANDARD, "{\"id\":77,\"price\":30}");
        send(DELETE, "{\"ids\":[77]}");
        send(JAPANESE, "{\"id\":77,\"price\":50}");
        assertEquals(1, events.size());
        assertEquals(30000, events.get(0).interactionValue());
        assertEquals(2, dispatcher.superChats().invalidMessages());
        assertEquals(1, dispatcher.reconciliation().amountOverflows());
        assertEquals(1, dispatcher.reconciliation().duplicateGifts());
    }

    @Test
    void missingIdsNeverMergeEvenWhenTextIsAbsent() throws IOException {
        send(STANDARD, "{\"price\":30}");
        send(JAPANESE, "{\"price\":30,\"id\":0}");
        assertEquals(2, events.size());
        assertEquals(2, dispatcher.superChats().missingIds());
        assertEquals(2, dispatcher.reconciliation().missingMessageIds());
        assertTrue(events.get(0).metadata().user().isAnonymous());
        assertTrue(events.get(0).superChat().orElseThrow().message().isEmpty());
    }

    @Test
    void sharesGiftRemainderWithoutSharingTransactionNamespace() throws IOException {
        send("SEND_GIFT", "{\"tid\":77,\"price\":600,\"num\":1,\"coin_type\":\"gold\"}");
        send(STANDARD, "{\"id\":77,\"price\":30}");
        send("SEND_GIFT", "{\"tid\":78,\"price\":400,\"num\":1,\"coin_type\":\"gold\",\"blind_gift\":{}}");
        send(JAPANESE, "{\"id\":78,\"price\":50}");
        assertEquals(4, events.size());
        var system = new InteractionSystem(new InteractionRules(1, 1000));
        assertTrue(system.accept(events.get(0)).isEmpty());
        assertEquals(30, system.accept(events.get(1)).orElseThrow().count());
        assertEquals(1, system.accept(events.get(2)).orElseThrow().count());
        assertEquals(50, system.accept(events.get(3)).orElseThrow().count());
    }
}
