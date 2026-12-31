package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.event.*;
import com.r7trztrz.roachopia.bilibili.protocol.*;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;

import static com.r7trztrz.roachopia.core.live.LiveRoomStatus.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the wire decoder, joined route and independent listener across transport changes.
 *
 * @author Simon Tian
 */
class RoomStatusDispatchTest {
    private final ScheduledExecutorService serial = Executors.newSingleThreadScheduledExecutor();
    private final CommandDispatcher commands = new CommandDispatcher(serial);
    private final JoinProbe probe = new JoinProbe();
    private final LiveSession session = new LiveSession(LivePlatform.BILIBILI, probe);
    private final LiveSession.Attempt first = session.start();
    private final Consumer<BilibiliCommand> route;

    RoomStatusDispatchTest() {
        first.acknowledged("42", OFFLINE);
        route = commands.bind(first);
    }

    @AfterEach
    void stop() {
        commands.close();
        serial.shutdownNow();
    }

    private static BilibiliCommand parse(String json) throws IOException {
        var bytes = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, json.getBytes(UTF_8));
        return CommandDecoder.decode(PacketDecoder.decode(bytes).get(0), Instant.EPOCH);
    }

    private LiveDiagnostics.RoomStatuses snapshot() {
        return commands.roomStatuses(session.roomSynchronizations());
    }

    @Test
    void deliversOnlyChangesAndSeparatesDuplicatesFromForeignRooms() throws IOException {
        route.accept(parse("{\"cmd\":\"LIVE\",\"roomid\":42,\"data\":{\"room_id\":\"42\"}}"));
        assertEquals(LIVE, probe.lastStatus);
        route.accept(parse("{\"cmd\":\"LIVE:1\"}"));
        route.accept(parse("{\"cmd\":\"LIVE\",\"roomId\":\"42\"}"));
        route.accept(parse("{\"cmd\":\"PREPARING\",\"roomid\":\"41\"}"));
        assertEquals(LIVE, session.roomStatus().orElseThrow());
        route.accept(parse("{\"cmd\":\"PREPARING\",\"roomid\":\"42\"}"));
        assertEquals(OFFLINE, probe.lastStatus);
        route.accept(parse("{\"cmd\":\"PREPARING\"}"));
        route.accept(parse("{\"cmd\":\"LIVE\"}"));
        assertEquals(new LiveDiagnostics.RoomStatuses(4, 3, 3, 3, 1, 0, 1), snapshot());
        assertEquals(3, probe.transitions);
        assertEquals(1, probe.syncs);
        assertEquals(LIVE, probe.lastStatus);
        assertEquals(ConnectionState.CONNECTED, session.state());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "42.0", "true", "null", "[]", "{}", "\"\"", "\" 42\"",
            "\"042\"", "\"+42\"", "\"9223372036854775808\"", "9223372036854775808"})
    void rejectsInvalidExplicitIdentifiers(String id) throws IOException {
        route.accept(parse("{\"cmd\":\"LIVE\",\"data\":{\"roomid\":" + id + "}}"));
        assertEquals(1, snapshot().invalidMessages());
        assertEquals(OFFLINE, probe.lastStatus);
        assertEquals(0, probe.transitions);
    }

    @Test
    void conflictingFieldsDoNotPoisonTheNextNotification() throws IOException {
        route.accept(parse("{\"cmd\":\"LIVE\",\"roomid\":42,\"data\":{\"room_id\":99}}"));
        assertEquals(1, snapshot().invalidMessages());
        assertEquals(OFFLINE, probe.lastStatus);
        route.accept(parse("{\"cmd\":\"LIVE\"}"));
        assertEquals(LIVE, probe.lastStatus);
    }

    @Test
    void retryKeepsLastStatusAndSynchronizesEvenWhenUnchanged() throws IOException {
        var live = parse("{\"cmd\":\"LIVE\"}");
        var preparing = parse("{\"cmd\":\"PREPARING\"}");
        route.accept(live);
        var retry = first.retry().orElseThrow();
        assertEquals(ConnectionState.RECONNECTING, session.state());
        route.accept(preparing);
        assertEquals(LIVE, session.roomStatus().orElseThrow());
        retry.acknowledged("42", LIVE);
        retry.acknowledged("42", OFFLINE);
        route.accept(preparing);
        assertEquals(2, probe.syncs);
        assertEquals(1, probe.transitions);
        assertEquals(0, snapshot().preparingNotifications());
        commands.bind(retry).accept(preparing);
        var next = retry.retry().orElseThrow();
        next.acknowledged("42", REPLAY);
        assertEquals(REPLAY, probe.lastStatus);
        assertEquals(3, probe.syncs);
        assertEquals(2, probe.transitions);
        assertEquals(new LiveDiagnostics.RoomStatuses(1, 1, 2, 0, 0, 0, 3), snapshot());
    }
}
