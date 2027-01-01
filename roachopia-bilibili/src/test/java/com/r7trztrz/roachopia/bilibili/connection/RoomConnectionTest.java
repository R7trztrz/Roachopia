package com.r7trztrz.roachopia.bilibili.connection;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.room.LoopbackRooms;
import com.r7trztrz.roachopia.bilibili.transport.LoopbackSocketServer;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

import static com.r7trztrz.roachopia.bilibili.protocol.PacketOperation.*;
import static com.r7trztrz.roachopia.bilibili.protocol.PacketVersion.CONTROL;
import static com.r7trztrz.roachopia.core.live.ConnectionPhase.*;
import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the complete socket-to-session handshake with synthetic credentials
 * and a local peer. The monotonic clock can advance ahead of queued timers.
 *
 * @author Simon Tian
 */
@Timeout(15)
class RoomConnectionTest {
    private final LoopbackSocketServer server = new LoopbackSocketServer();
    private final ScheduledExecutorService serial = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final JoinProbe probe = new JoinProbe();
    private final LiveSession session = new LiveSession(LivePlatform.BILIBILI, probe);
    private final AtomicLong clock = new AtomicLong();
    private RoomConnection connection;

    private byte[] start(Duration timeout) throws Exception {
        server.start();
        server.ready.get(5, SECONDS);
        serial.submit(() -> {
            connection = new RoomConnection(session.start(), HttpClient.newHttpClient(), worker, serial,
                    timeout, clock::get);
            connection.open(LoopbackRooms.plan(), server::connect);
        }).get(5, SECONDS);
        return server.received.get(5, SECONDS);
    }

    private void reply(String body) throws Exception {
        server.peer.get(5, SECONDS).send(PacketEncoder.encode(AUTH_REPLY, CONTROL, body.getBytes(UTF_8)));
    }

    private void expectFailure(LiveConnectionException.Reason reason) {
        var failure = assertThrows(ExecutionException.class,
                () -> session.firstJoin().toCompletableFuture().get(5, SECONDS));
        assertEquals(reason, assertInstanceOf(LiveConnectionException.class, failure.getCause()).reason());
        assertEquals(ConnectionState.FAILED, session.state());
        assertNull(probe.resolvedRoom);
    }

    private void disconnect() {
        session.beginDisconnect();
        if (connection != null) connection.close();
        session.disconnected();
    }

    @AfterEach
    void cleanup() throws Exception {
        try {
            serial.submit(this::disconnect).get(5, SECONDS);
            server.stop(1000);
        } finally {
            worker.shutdownNow();
            serial.shutdownNow();
        }
    }

    private void openAccount(FixtureRoomAccess access, boolean expireBeforeOpen) throws Exception {
        server.start();
        server.ready.get(5, SECONDS);
        serial.submit(() -> {
            connection = new RoomConnection(session.start(), HttpClient.newHttpClient(), worker, serial,
                    Duration.ofSeconds(10), clock::get);
            connection.open(access.plan(), socket -> {
                access.expired = expireBeforeOpen;
                server.connect(socket);
            }, access);
        }).get(5, SECONDS);
    }

    @Test void authenticatedJoinUsesBoundUidAndWaitsForAcknowledgement() throws Exception {
        openAccount(new FixtureRoomAccess(), false);
        var auth = PacketDecoder.decode(server.received.get(5, SECONDS)).get(0);
        assertEquals(AUTH, auth.operation());
        var body = new JsonMapper().readTree(UTF_8.decode(auth.body()).toString());
        assertEquals(99, body.path("uid").asLong());
        assertEquals(42, body.path("roomid").asLong());
        assertEquals("synthetic-device", body.path("buvid").asText());
        assertEquals("fixture", body.path("key").asText());
        assertFalse(body.toString().contains("SESSDATA"));
        assertFalse(session.firstJoin().toCompletableFuture().isDone());
        reply("{\"code\":0}");
        session.firstJoin().toCompletableFuture().get(5, SECONDS);
        assertEquals(ConnectionState.CONNECTED, session.state());
    }

    @Test void expirationBetweenSocketCreationAndOpenBlocksJoin() throws Exception {
        openAccount(new FixtureRoomAccess(), true);
        expectFailure(LOGIN_EXPIRED);
        assertFalse(server.received.isDone());
    }

    @Test
    void sendsCanonicalGuestRequestAndWaitsForExplicitAck() throws Exception {
        var packets = PacketDecoder.decode(start(Duration.ofSeconds(10)));
        assertEquals(1, packets.size());
        var auth = packets.get(0);
        assertEquals(AUTH, auth.operation());
        assertEquals(CONTROL, auth.version());
        var body = new JsonMapper().readTree(UTF_8.decode(auth.body()).toString());
        assertEquals(42, body.required("roomid").longValue());
        assertEquals(0, body.required("uid").longValue());
        assertEquals(3, body.required("protover").intValue());
        assertEquals("fixture", body.required("key").textValue());
        assertEquals(List.of(OPENING_SOCKET, WAITING_FOR_ACK), probe.phases);
        assertEquals(ConnectionState.CONNECTING, session.state());
        assertFalse(session.firstJoin().toCompletableFuture().isDone());
        reply("{\"code\":0}");
        session.firstJoin().toCompletableFuture().get(5, SECONDS);
        assertEquals("42", probe.resolvedRoom);
        assertEquals(ConnectionState.CONNECTED, session.state());
    }

    @Test
    void heartbeatStartsAfterAckAndLateReplyCannotReviveTheSocket() throws Exception {
        start(Duration.ofSeconds(10));
        assertFalse(server.secondReceived.isDone());
        reply("{\"code\":0}");
        var heartbeat = PacketDecoder.decode(server.secondReceived.get(5, SECONDS)).get(0);
        assertEquals(HEARTBEAT, heartbeat.operation());
        assertEquals(CONTROL, heartbeat.version());
        assertEquals(0, heartbeat.body().remaining());
        assertEquals(1L, serial.submit(connection::heartbeatsSent).get(5, SECONDS));

        clock.set(SECONDS.toNanos(55));
        server.peer.get(5, SECONDS).send(PacketEncoder.encode(HEARTBEAT_REPLY, CONTROL, new byte[4]));
        assertEquals(TIMEOUT, probe.failure.get(5, SECONDS));
        assertEquals(ConnectionState.FAILED, session.state());
        assertEquals(0L, serial.submit(connection::heartbeatReplies).get(5, SECONDS));
        session.firstJoin().toCompletableFuture().get(5, SECONDS);
        server.disconnected.get(5, SECONDS);
    }

    @Test
    void explicitRefusalTerminatesImmediately() throws Exception {
        start(Duration.ofSeconds(10));
        reply("{\"code\":-1,\"message\":\"private\"}");
        expectFailure(ACCESS_DENIED);
    }

    @Test
    void invalidAckDoesNotUseThreeMessageGracePeriod() throws Exception {
        start(Duration.ofSeconds(10));
        reply("{}");
        expectFailure(PROTOCOL);
    }

    @Test
    void silentPeerTimesOut() throws Exception {
        start(Duration.ofMillis(500));
        expectFailure(TIMEOUT);
    }

    @Test
    void expiredAckCannotWinAgainstQueuedTimer() throws Exception {
        start(Duration.ofSeconds(10));
        clock.set(SECONDS.toNanos(10));
        reply("{\"code\":0}");
        expectFailure(TIMEOUT);
    }

    @Test
    void localCloseInvalidatesJoinAndCancelsTimer() throws Exception {
        start(Duration.ofSeconds(10));
        serial.submit(this::disconnect).get(5, SECONDS);
        assertTrue(session.firstJoin().toCompletableFuture().isCompletedExceptionally());
        assertEquals(ConnectionState.DISCONNECTED, session.state());
        assertNull(probe.resolvedRoom);
    }
}
