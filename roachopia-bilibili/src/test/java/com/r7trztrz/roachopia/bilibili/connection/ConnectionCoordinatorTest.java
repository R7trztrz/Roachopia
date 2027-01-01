package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.bilibili.protocol.*;
import com.r7trztrz.roachopia.bilibili.transport.LoopbackSocketServer;
import com.r7trztrz.roachopia.bilibili.room.ChannelDiscovery;
import com.r7trztrz.roachopia.bilibili.room.LoopbackRooms;
import com.r7trztrz.roachopia.core.live.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Drives session commands against real loopback HTTP lookups. No live credentials
 * or external destinations are used.
 *
 * @author Simon Tian
 */
@Timeout(15)
class ConnectionCoordinatorTest {
    private static final LiveConnectionRequest REQUEST =
            new LiveConnectionRequest("7", LiveConnectionRequest.Mode.ANONYMOUS);
    private final JoinProbe probe = new JoinProbe();
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicInteger channels = new AtomicInteger();
    private final CountDownLatch entered = new CountDownLatch(1);
    private volatile CountDownLatch gate = new CountDownLatch(0);
    private volatile int status = 503;
    private final Set<Thread> workers = ConcurrentHashMap.newKeySet();
    private final Set<Thread> dispatchers = ConcurrentHashMap.newKeySet();
    private HttpServer http;
    private ConnectionCoordinator owner;
    private BiConsumer<RoomConnection, ConnectionPlan> open = (socket, plan) -> {
        throw new IllegalStateException("Unexpected socket");
    };

    @BeforeEach
    void start() throws Exception {
        http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/room", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                int response = status;
                entered.countDown();
                try {
                    if (!gate.await(5, SECONDS)) return;
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    return;
                }
                int room = "id=8".equals(exchange.getRequestURI().getQuery()) ? 43 : 42;
                byte[] body = "{\"code\":0,\"data\":{\"room_id\":%d,\"live_status\":1,\"uid\":99}}".formatted(room).getBytes(UTF_8);
                exchange.sendResponseHeaders(response, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        http.createContext("/channel", exchange -> {
            try (exchange) {
                int n = channels.incrementAndGet();
                byte[] body = """
                        {"code":0,"data":{"token":"test-%d","host_list":[
                        {"host":"a.bilibili.com","wss_port":443},{"host":"b.bilibili.com","wss_port":443}]}}
                        """.formatted(n).getBytes(UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        http.start();
        int port = http.getAddress().getPort();
        var client = new BilibiliHttpClient();
        var uri = URI.create("http://127.0.0.1:" + port + "/channel");
        owner = new ConnectionCoordinator(LoopbackRooms.at(client, port),
                new ChannelDiscovery(client, (id, remaining) -> {
                    workers.add(Thread.currentThread());
                    return HttpRequest.newBuilder(uri).build();
                }), (socket, plan) -> {
                    dispatchers.add(Thread.currentThread());
                    open.accept(socket, plan);
                });
    }

    @AfterEach
    void shutdown() throws Exception {
        owner.close();
        owner.disconnect().toCompletableFuture().get(3, SECONDS);
        shared.close();
        http.stop(0);
    }

    private final FixtureRoomAccess access = new FixtureRoomAccess();
    private final ConnectionExecutors shared = new ConnectionExecutors();

    private CompletableFuture<Void> loginJoin(LoopbackSocketServer... peers) throws Exception {
        owner.close();
        owner.disconnect().toCompletableFuture().get(2, SECONDS);
        var client = new BilibiliHttpClient();
        var index = new AtomicInteger();
        for (var peer : peers) {
            peer.start();
            peer.ready.get(3, SECONDS);
        }
        owner = new ConnectionCoordinator(LoopbackRooms.at(client, http.getAddress().getPort()),
                new ChannelDiscovery(client, (id, remaining) -> { throw new AssertionError("Guest fallback"); }),
                (socket, plan) -> socket.open(plan, peers[index.getAndIncrement()]::connect, access), shared, access);
        access.validation.complete(access.identity);
        return owner.connect(new LiveConnectionRequest("7", LiveConnectionRequest.Mode.AUTHENTICATED), probe)
                .toCompletableFuture();
    }

    private void reject(LoopbackSocketServer peer) throws Exception {
        peer.received.get(3, SECONDS);
        peer.peer.get().send(PacketEncoder.encode(PacketOperation.AUTH_REPLY, PacketVersion.CONTROL,
                "{\"code\":-101}".getBytes(UTF_8)));
    }

    @Test void rejectionRefreshesOnceAndThenStops() throws Exception {
        status = 200;
        var first = new LoopbackSocketServer();
        var second = new LoopbackSocketServer();
        try {
            var join = loginJoin(first, second);
            reject(first);
            access.recovery.complete(null);
            reject(second);
            assertThrows(ExecutionException.class, () -> join.get(4, SECONDS));
            assertEquals(ACCESS_DENIED, probe.failure.get(3, SECONDS));
            assertEquals(1, access.checks.get());
            assertEquals(2, access.lookups.get());
            assertEquals(2, calls.get());
            var data = owner.loginDiagnostics().toCompletableFuture().get();
            assertEquals(2, data.rejectedJoins());
            assertEquals(1, data.tokenRefreshes());
            assertEquals(1, data.identityChecks());
        } finally {
            first.stop(1000);
            second.stop(1000);
        }
    }

    @Test void successfulRevalidationCanRecoverAndLogoutStopsOnlyTheRoom() throws Exception {
        status = 200;
        var first = new LoopbackSocketServer();
        var second = new LoopbackSocketServer();
        try {
            var join = loginJoin(first, second);
            reject(first);
            access.recovery.complete(null);
            acknowledge(second);
            join.get(3, SECONDS);
            shared.dispatcher.submit(() -> owner.loginEnded(false)).get();
            second.disconnected.get(3, SECONDS);
            assertEquals(ConnectionState.DISCONNECTED, owner.state());
            var data = owner.loginDiagnostics().toCompletableFuture().get();
            assertEquals(1, data.joined());
            assertEquals(1, data.sessionStops());
        } finally {
            first.stop(1000);
            second.stop(1000);
        }
    }

    @Test void failedIdentityCheckNeverRequestsAnotherToken() throws Exception {
        status = 200;
        var peer = new LoopbackSocketServer();
        try {
            var join = loginJoin(peer);
            reject(peer);
            access.recovery.completeExceptionally(new LiveConnectionException(LOGIN_UNVERIFIED));
            assertThrows(ExecutionException.class, () -> join.get(3, SECONDS));
            assertEquals(LOGIN_UNVERIFIED, probe.failure.get(3, SECONDS));
            assertEquals(1, access.lookups.get());
            assertEquals(1, access.checks.get());
        } finally {
            peer.stop(1000);
        }
    }

    @Test void logoutDuringRevalidationPreventsLateRecovery() throws Exception {
        status = 200;
        var peer = new LoopbackSocketServer();
        try {
            var join = loginJoin(peer);
            reject(peer);
            long end = System.nanoTime() + SECONDS.toNanos(3);
            while (access.checks.get() == 0 && System.nanoTime() < end) Thread.sleep(10);
            assertEquals(1, access.checks.get());
            shared.dispatcher.submit(() -> owner.loginEnded(false)).get();
            access.recovery.complete(null);
            var diagnostics = owner.loginDiagnostics().toCompletableFuture().get();
            assertEquals(1, diagnostics.sessionStops());
            assertTrue(join.isCompletedExceptionally());
            assertEquals(ConnectionState.DISCONNECTED, owner.state());
            assertEquals(1, calls.get());
        } finally {
            peer.stop(1000);
        }
    }

    @Test void httpDenialDoesNotRevalidateOrRetry() throws Exception {
        status = 403;
        var join = loginJoin();
        assertThrows(ExecutionException.class, () -> join.get(3, SECONDS));
        assertEquals(ACCESS_DENIED, probe.failure.get(3, SECONDS));
        assertEquals(0, access.checks.get());
        assertEquals(1, calls.get());
    }

    @Test void expiryDuringBackoffInvalidatesReservedAttempt() throws Exception {
        var join = loginJoin();
        assertNotNull(probe.retries.poll(3, SECONDS));
        shared.dispatcher.submit(() -> owner.loginEnded(true)).get();
        assertThrows(ExecutionException.class, () -> join.get(3, SECONDS));
        assertEquals(LOGIN_EXPIRED, probe.failure.get(3, SECONDS));
        assertFalse(owner.retryNow().toCompletableFuture().get());
        assertEquals(1, calls.get());
    }

    @Test
    void switchesRoomsWithoutRetainingSocketsTimersOrOwnedThreads() throws Exception {
        status = 200;
        var ids = new HashSet<UUID>();
        for (int i = 0; i < 6; i++) {
            var peer = new LoopbackSocketServer();
            peer.start();
            try {
                peer.ready.get(3, SECONDS);
                open = (socket, plan) -> socket.open(plan, peer::connect);
                var request = new LiveConnectionRequest(i % 2 == 0 ? "7" : "8", LiveConnectionRequest.Mode.ANONYMOUS);
                var join = owner.connect(request, probe).toCompletableFuture();
                acknowledge(peer);
                join.get(3, SECONDS);
                var sample = owner.diagnostics().toCompletableFuture().get(3, SECONDS);
                assertTrue(ids.add(sample.sessionId().orElseThrow()));
                assertEquals(i % 2 == 0 ? "42" : "43", sample.roomId().orElseThrow());
                assertEquals(1, sample.traffic().heartbeatsSent());
                assertEquals(0, sample.totalRetries());
                owner.disconnect().toCompletableFuture().get(3, SECONDS);
                peer.disconnected.get(3, SECONDS);
                assertEquals(ConnectionState.DISCONNECTED, owner.state());
            } finally {
                peer.stop(1000);
            }
        }
        assertTrue(probe.retries.isEmpty());
        assertFalse(probe.failure.isDone());
        assertEquals(1, workers.size());
        assertEquals(1, dispatchers.size());
        owner.close();
        owner.disconnect().toCompletableFuture().get(3, SECONDS);
        for (var thread : List.of(workers.iterator().next(), dispatchers.iterator().next())) {
            thread.join(2000);
            assertFalse(thread.isAlive(), thread.getName());
        }
    }

    @Test
    void manualRetryUsesThePendingSlotAndPreservesFinalFailure() throws Exception {
        var first = owner.connect(REQUEST, probe).toCompletableFuture();
        for (int i = 1; i <= 5; i++) {
            var info = probe.retries.poll(3, SECONDS);
            assertNotNull(info);
            assertEquals(i, info.attempt());
            assertEquals(NETWORK, info.reason());
            assertEquals(ConnectionState.RECONNECTING, owner.state());
            var waiting = owner.diagnostics().toCompletableFuture().get(3, SECONDS);
            assertEquals(ConnectionPhase.WAITING_TO_RETRY, waiting.phase().orElseThrow());
            assertEquals(info, waiting.pendingRetry().orElseThrow());
            assertEquals(i - 1, waiting.totalRetries());
            assertEquals(i, waiting.consecutiveRetries());
            assertFalse(first.isDone());
            assertTrue(owner.retryNow().toCompletableFuture().get(3, SECONDS));
        }
        var error = assertThrows(ExecutionException.class, () -> first.get(3, SECONDS));
        var terminal = assertInstanceOf(LiveConnectionException.class, error.getCause());
        assertEquals(NETWORK, terminal.reason());
        assertTrue(terminal.retriesExhausted());
        assertTrue(probe.exhausted);
        var failed = owner.diagnostics().toCompletableFuture().get(3, SECONDS);
        assertTrue(failed.retriesExhausted());
        assertEquals(NETWORK, failed.lastFailure().orElseThrow());
        assertTrue(failed.pendingRetry().isEmpty());
        assertEquals(5, failed.totalRetries());
        assertEquals(6, calls.get());
        assertEquals(1, probe.sessions.stream().distinct().count());
        assertFalse(owner.retryNow().toCompletableFuture().join());
        assertEquals(5, probe.phases.stream().filter(p -> p == ConnectionPhase.WAITING_TO_RETRY).count());
    }

    @Test
    void malformedCommandsDoNotDisconnectOrPoisonValidSiblings() throws Exception {
        var server = new LoopbackSocketServer();
        server.start();
        try {
            server.ready.get(3, SECONDS);
            status = 200;
            open = (socket, plan) -> socket.open(plan, server::connect);
            var join = owner.connect(REQUEST, probe).toCompletableFuture();
            acknowledge(server);
            join.get(3, SECONDS);
            var peer = server.peer.get();
            for (int i = 0; i < 3; i++) peer.send(command("{"));
            var batch = new java.io.ByteArrayOutputStream();
            batch.writeBytes(command("{\"cmd\":\"DANMU_MSG:1\"}"));
            batch.writeBytes(command("{\"cmd\":\"DANMU_MSG:1\",\"info\":[[],\"chat\"]}"));
            batch.writeBytes(command("{}"));
            batch.writeBytes(command("{\"cmd\":\"DANMU_MSG\",\"info\":[[],\"chat\",[77,\"guest\"]]}"));
            batch.writeBytes(command("{\"cmd\":\"CUSTOM_COMMAND\"}"));
            peer.send(batch.toByteArray());
            peer.close(1008, "done");
            assertEquals(ACCESS_DENIED, probe.failure.get(5, SECONDS));
            var end = owner.diagnostics().toCompletableFuture().get(3, SECONDS);
            assertEquals(0, end.traffic().decodeFailures());
            assertEquals(8, end.traffic().businessPackets());
            assertEquals(4, end.commands().malformed());
            assertEquals(3L, end.commands().recognized().get("DANMU_MSG"));
            assertEquals(1, end.commands().invalidDanmaku());
            assertEquals(2, end.commands().danmakuEvents());
            assertEquals(2, probe.chats);
            assertEquals(2, end.reconciliation().missingMessageIds());
            assertEquals(0, end.reconciliation().duplicateDanmaku());
            assertEquals(1, probe.anonymous);
            assertFalse(probe.invalidDelivery);
            assertEquals(1L, end.commands().unknownNames().get("CUSTOM_COMMAND"));
            assertTrue(probe.retries.isEmpty());
        } finally {
            owner.disconnect().toCompletableFuture().get(3, SECONDS);
            server.stop(1000);
        }
    }

    @Test
    void reconcilesMixedBroadcastTrafficThroughOneSocket() throws Exception {
        var server = new LoopbackSocketServer();
        server.start();
        try {
            server.ready.get(3, SECONDS);
            status = 200;
            open = (socket, plan) -> socket.open(plan, server::connect);
            var join = owner.connect(REQUEST, probe).toCompletableFuture();
            acknowledge(server);
            join.get(3, SECONDS);

            // One frame mixes independent purchases, echoes and a pending display across a broadcast boundary.
            String ordinary = """
                    {"cmd":"SEND_GIFT","data":{"tid":"ordinary","num":5,"price":100,"coin_type":"gold"}}
                    """;
            var messages = List.of(
                    "{\"cmd\":\"DANMU_MSG\",\"info\":[[],\"chat\"]}",
                    ordinary, "{\"cmd\":\"COMBO_SEND\"}", ordinary,
                    """
                    {"cmd":"SEND_GIFT","data":{"tid":"box","giftId":42,"num":1,"price":5200,
                    "total_coin":5000,"coin_type":"gold","blind_gift":{}}}
                    """,
                    "{\"cmd\":\"SUPER_CHAT_MESSAGE\",\"data\":{\"id\":77,\"price\":30}}",
                    "{\"cmd\":\"SUPER_CHAT_MESSAGE_JPN\",\"data\":{\"id\":\"77\",\"price\":30}}",
                    """
                    {"cmd":"REVENUE_DISPLAY_EFFECT","data":{"send_id":"9001","revenue_display_effect":[{
                    "tid":"interactive_pay:9001","danmaku":{"gift_num":1,"combo_num":1,"total_num":1},
                    "combo_bar":{"combo_id":"9001","gift_id":42,"gift_name":"fixture","price":100,
                    "total_coin":100,"real_single_price":100,"is_blind_gift":0,"batch":0,"count":1,"gift_num":1}}]}}
                    """,
                    "{\"cmd\":\"PREPARING\",\"roomid\":\"42\"}",
                    """
                    {"cmd":"USER_TOAST_MSG_V2","data":{"guard_info":{"guard_level":3},
                    "pay_info":{"payflow_id":"777","price":138000}}}
                    """,
                    "{\"cmd\":\"LIVE\",\"roomid\":42}");
            var batch = new java.io.ByteArrayOutputStream();
            for (String message : messages) batch.writeBytes(command(message));
            var peer = server.peer.get();
            peer.send(batch.toByteArray());
            // A terminal close drains the outstanding interactive order before reporting failure.
            peer.close(1008, "done");
            assertEquals(ACCESS_DENIED, probe.failure.get(5, SECONDS));
            var end = owner.diagnostics().toCompletableFuture().get(3, SECONDS);
            assertEquals(messages.size(), end.traffic().businessPackets());
            assertEquals(2, end.roomStatuses().transitions());
            assertEquals(LiveRoomStatus.LIVE, end.roomStatus().orElseThrow());
            assertEquals(1, probe.chats);
            assertEquals(1, probe.gifts);
            assertEquals(1, probe.boxes);
            assertEquals(1, probe.superChats);
            assertEquals(1, probe.guards);
            assertEquals(1, probe.interactive);
            assertEquals(2, end.reconciliation().duplicateGifts());
            assertEquals(0, end.reconciliation().pendingOrders());
            assertFalse(probe.invalidDelivery);
            assertEquals(500 + 5200 + 30000 + 138000 + 100, probe.totalGold().longValueExact());
            assertEquals(probe.totalGold(), end.revenue().deliveredGold());
            assertEquals(probe.totalGold(), end.revenue().correctedGold());
        } finally {
            owner.disconnect().toCompletableFuture().get(3, SECONDS);
            server.stop(1000);
        }
    }

    private static byte[] command(String body) {
        return PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, body.getBytes(UTF_8));
    }

    @Test
    void automaticRecoveryRejoinsOnAnotherEndpointAndResumesHeartbeat() throws Exception {
        var first = new LoopbackSocketServer();
        var second = new LoopbackSocketServer();
        first.start();
        second.start();
        try {
            first.ready.get(3, SECONDS);
            second.ready.get(3, SECONDS);
            var hosts = new CopyOnWriteArrayList<String>();
            status = 200;
            open = (socket, plan) -> {
                hosts.add(plan.endpoint().host());
                var target = hosts.size() == 1 ? first : second;
                socket.open(plan, target::connect);
            };
            var join = owner.connect(REQUEST, probe).toCompletableFuture();
            acknowledge(first);
            join.get(3, SECONDS);
            var initial = owner.diagnostics().toCompletableFuture().get(3, SECONDS);
            assertEquals(1, initial.traffic().receivedMessages());
            assertTrue(initial.sinceHeartbeatReply().isEmpty());
            first.peer.get().close(1011, "service unavailable");
            var info = probe.retries.poll(3, SECONDS);
            assertNotNull(info);
            assertEquals(1, info.attempt());
            assertEquals(NETWORK, info.reason());
            acknowledge(second);
            assertEquals(ConnectionState.CONNECTED, owner.state());
            assertEquals(List.of("a.bilibili.com", "b.bilibili.com"), hosts);
            assertEquals(2, calls.get());
            assertEquals(2, channels.get());
            assertEquals(1, owner.totalRetries());
            assertEquals(1, probe.sessions.stream().distinct().count());
            assertEquals(List.of(ConnectionState.CONNECTING, ConnectionState.CONNECTED,
                    ConnectionState.RECONNECTING, ConnectionState.CONNECTED), probe.states);
            assertFalse(probe.failure.isDone());
            var restored = owner.diagnostics().toCompletableFuture().get(3, SECONDS);
            assertEquals(initial.sessionId(), restored.sessionId());
            assertEquals(2, restored.traffic().receivedMessages());
            assertEquals(2, restored.traffic().heartbeatsSent());
            assertEquals(2 * initial.traffic().receivedBytes(), restored.traffic().receivedBytes());
            assertEquals(initial.traffic().peakMessageBytes(), restored.traffic().peakMessageBytes());
            assertEquals(1, initial.traffic().receivedMessages());
            assertFalse(restored.toString().contains("test-"));
            second.peer.get().close(1008, "policy");
            assertEquals(ACCESS_DENIED, probe.failure.get(3, SECONDS));
            assertFalse(join.isCompletedExceptionally());
            var ended = owner.diagnostics().toCompletableFuture().get(3, SECONDS);
            assertEquals(restored.traffic(), ended.traffic());
            assertEquals(ACCESS_DENIED, ended.lastFailure().orElseThrow());
            owner.disconnect().toCompletableFuture().get(3, SECONDS);
            assertEquals(ended.traffic(), owner.diagnostics().toCompletableFuture().get(3, SECONDS).traffic());
            status = 403;
            assertThrows(ExecutionException.class,
                    () -> owner.connect(REQUEST, probe).toCompletableFuture().get(3, SECONDS));
            var fresh = owner.diagnostics().toCompletableFuture().get(3, SECONDS);
            assertEquals(LiveDiagnostics.Traffic.EMPTY, fresh.traffic());
            assertEquals(0, fresh.totalRetries());
            assertNotEquals(ended.sessionId(), fresh.sessionId());
            assertTrue(probe.retries.isEmpty());
        } finally {
            owner.disconnect().toCompletableFuture().get(3, SECONDS);
            first.stop(1000);
            second.stop(1000);
        }
    }

    private void acknowledge(LoopbackSocketServer server) throws Exception {
        byte[] request = server.received.get(4, SECONDS);
        assertEquals(PacketOperation.AUTH, PacketDecoder.decode(request).get(0).operation());
        server.peer.get().send(PacketEncoder.encode(PacketOperation.AUTH_REPLY, PacketVersion.CONTROL,
                "{\"code\":0}".getBytes(UTF_8)));
        var next = server.secondReceived.get(3, SECONDS);
        assertEquals(PacketOperation.HEARTBEAT, PacketDecoder.decode(next).get(0).operation());
    }

    @Test
    void firstJoinRemainsPendingUntilSuccessfulRetry() throws Exception {
        var server = new LoopbackSocketServer();
        server.start();
        try {
            server.ready.get(3, SECONDS);
            open = (socket, plan) -> socket.open(plan, server::connect);
            var join = owner.connect(REQUEST, probe).toCompletableFuture();
            assertNotNull(probe.retries.poll(3, SECONDS));
            assertFalse(join.isDone());
            status = 200;
            assertTrue(owner.retryNow().toCompletableFuture().get(3, SECONDS));
            assertFalse(owner.retryNow().toCompletableFuture().get(3, SECONDS));
            acknowledge(server);
            join.get(3, SECONDS);
            assertEquals(1, owner.totalRetries());
            assertEquals(2, calls.get());
            assertFalse(probe.failure.isDone());
        } finally {
            owner.disconnect().toCompletableFuture().get(3, SECONDS);
            server.stop(1000);
        }
    }

    @Test
    void closingDuringDelayInvalidatesCommandsAndThePendingJoin() throws Exception {
        var join = owner.connect(REQUEST, probe).toCompletableFuture();
        assertNotNull(probe.retries.poll(3, SECONDS));
        owner.close();
        owner.close();
        owner.disconnect().toCompletableFuture().get(3, SECONDS);
        assertTrue(join.isCompletedExceptionally());
        assertEquals(ConnectionState.DISCONNECTED, owner.state());
        assertFalse(owner.retryNow().toCompletableFuture().join());
        assertEquals(0, owner.totalRetries());
        assertThrows(CompletionException.class, () -> owner.connect(REQUEST, probe).toCompletableFuture().join());
    }

    @Test
    void cancelsPendingHttpAndDropsItsLateResult() throws Exception {
        gate = new CountDownLatch(1);
        status = 200;
        var join = owner.connect(REQUEST, probe).toCompletableFuture();
        try {
            assertTrue(entered.await(3, SECONDS));
            owner.disconnect().toCompletableFuture().get(3, SECONDS);
            assertTrue(join.isCompletedExceptionally());
        } finally {
            gate.countDown();
        }
        status = 403;
        owner.connect(REQUEST, probe);
        assertEquals(ACCESS_DENIED, probe.failure.get(3, SECONDS));
        assertEquals(0, channels.get());
        assertTrue(probe.retries.isEmpty());
    }

    @Test
    void duplicateFailuresDoNotCreateParallelAttempts() throws Exception {
        status = 200;
        open = (socket, plan) -> {
            socket.onFailure(TIMEOUT);
            socket.onFailure(NETWORK);
        };
        owner.connect(REQUEST, probe);
        assertEquals(TIMEOUT, probe.retries.poll(3, SECONDS).reason());
        owner.disconnect().toCompletableFuture().get(3, SECONDS);
        assertTrue(probe.retries.isEmpty());
        assertEquals(1, channels.get());
        assertEquals(0, owner.totalRetries());
    }

    @Test
    void refusalEndsTheSessionWithoutBackoff() throws Exception {
        status = 403;
        var first = owner.connect(REQUEST, probe).toCompletableFuture();
        assertThrows(ExecutionException.class, () -> first.get(3, SECONDS));
        assertEquals(ACCESS_DENIED, probe.failure.get(3, SECONDS));
        assertFalse(probe.exhausted);
        assertTrue(probe.retries.isEmpty());
        assertEquals(1, calls.get());
    }

    @Test
    void disconnectCancelsBackoffAndAllowsFreshSession() throws Exception {
        var first = owner.connect(REQUEST, probe).toCompletableFuture();
        assertNotNull(probe.retries.poll(3, SECONDS));
        assertTrue(owner.connect(REQUEST, probe).toCompletableFuture().handle((v, e) -> e != null).join());
        owner.disconnect().toCompletableFuture().get(3, SECONDS);
        assertTrue(first.isCompletedExceptionally());
        assertFalse(owner.retryNow().toCompletableFuture().join());
        status = 429;
        var next = owner.connect(REQUEST, probe).toCompletableFuture();
        assertThrows(ExecutionException.class, () -> next.get(3, SECONDS));
        assertEquals(RATE_LIMITED, probe.failure.get(3, SECONDS));
        assertEquals(2, probe.sessions.stream().distinct().count());
        assertEquals(2, calls.get());
    }
}
