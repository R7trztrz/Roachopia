package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.bilibili.room.*;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static com.r7trztrz.roachopia.core.live.ConnectionPhase.*;
import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;
import static com.r7trztrz.roachopia.core.live.LiveConnectionRequest.Mode.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Drives the real HTTP client against a loopback room and channel. Latches
 * pin each cancellation window without relying on network timing.
 *
 * @author Simon Tian
 */
@Timeout(12)
class ConnectionInitializerTest implements LiveClientListener {
    private static final LiveConnectionRequest GUEST = new LiveConnectionRequest("7", ANONYMOUS);
    private static final String ROOM = """
            {"code":0,"data":{"room_id":42,"live_status":0,"uid":99}}
            """;
    private static final String CHANNEL = """
            {"code":0,"data":{"token":"fixture-secret","host_list":[
            {"host":"a.bilibili.com","wss_port":443},{"host":"b.bilibili.com","wss_port":443}]}}
            """;
    private final CountDownLatch release = new CountDownLatch(1);
    private final CountDownLatch entered = new CountDownLatch(1);
    private final List<ConnectionPhase> phases = new CopyOnWriteArrayList<>();
    private final AtomicInteger roomCalls = new AtomicInteger();
    private final AtomicInteger channelCalls = new AtomicInteger();
    private final AtomicLong clock = new AtomicLong();
    private final LiveSession session = new LiveSession(LivePlatform.BILIBILI, this);
    private final LiveSession.Attempt attempt = session.start();
    private final BilibiliHttpClient http = new BilibiliHttpClient();
    private HttpServer server;
    private ConnectionInitializer initializer;
    private volatile String roomResponse = ROOM;
    private volatile String stall = "";
    private Consumer<ConnectionPhase> hook = phase -> {};

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                boolean room = exchange.getRequestURI().getPath().equals("/room");
                (room ? roomCalls : channelCalls).incrementAndGet();
                if (exchange.getRequestURI().getPath().equals(stall)) {
                    entered.countDown();
                    awaitRelease();
                }
                String query = exchange.getRequestURI().getRawQuery();
                byte[] body = (room ? roomResponse : CHANNEL).getBytes(UTF_8);
                exchange.sendResponseHeaders(query.equals(room ? "id=7" : "id=42") ? 200 : 400, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        initializer = create((id, remaining) -> request(id), Deadline.DEFAULT);
    }

    private ConnectionInitializer create(ChannelDiscovery.RequestFactory factory, Duration budget) {
        return new ConnectionInitializer(LoopbackRooms.at(http, server.getAddress().getPort()),
                new ChannelDiscovery(http, factory), budget, clock::get);
    }

    private HttpRequest request(long roomId) {
        var uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/channel?id=" + roomId);
        return HttpRequest.newBuilder(uri).GET().build();
    }

    private void awaitRelease() {
        try {
            release.await(8, SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @AfterEach
    void stop() {
        release.countDown();
        initializer.close();
        server.stop(0);
    }

    @Override
    public void onStateChanged(UUID id, ConnectionState state) {
    }

    @Override
    public void onPhaseChanged(UUID id, ConnectionPhase phase) {
        phases.add(phase);
        hook.accept(phase);
    }

    @Override
    public void onRoomStatus(UUID id, String room, LiveRoomStatus status) {
        fail("Initialization must not acknowledge the join");
    }

    @Override
    public void onEvent(UUID id, LiveEvent event) {
        fail("Unexpected live event");
    }

    @Override
    public void onFailure(UUID id, LiveConnectionException.Reason reason) {
        fail("The client decides whether to retry an attempt");
    }

    private ConnectionPlan result(InitializationTask task) throws Exception {
        return task.result().toCompletableFuture().get(5, SECONDS);
    }

    private void cancelled(InitializationTask task) {
        var failure = assertThrows(ExecutionException.class, () -> result(task));
        assertInstanceOf(CancellationException.class, failure.getCause());
    }

    private void failed(InitializationTask task, LiveConnectionException.Reason reason) {
        var failure = assertThrows(ExecutionException.class, () -> result(task));
        assertEquals(reason, assertInstanceOf(LiveConnectionException.class, failure.getCause()).reason());
    }

    @Test
    void preparesOfflineAliasWithoutCompletingJoin() throws Exception {
        var task = initializer.start(GUEST, attempt, 1);
        var plan = result(task);
        assertEquals(7, plan.room().requestedRoomId());
        assertEquals(42, plan.channel().roomId());
        assertEquals(LiveRoomStatus.OFFLINE, plan.room().status());
        assertEquals("b.bilibili.com", plan.endpoint().host());
        assertFalse(plan.toString().contains("fixture-secret"));
        assertFalse(task.cancel());
        assertEquals(List.of(RESOLVING_ROOM, PREPARING_CHANNEL), phases);
        assertEquals(ConnectionState.CONNECTING, session.state());
        assertFalse(session.firstJoin().toCompletableFuture().isDone());
        var other = new RoomInfo(7, 43, LiveRoomStatus.LIVE, plan.room().ownerUid());
        assertThrows(IllegalArgumentException.class, () -> new ConnectionPlan(other, plan.channel(), plan.endpoint()));
        assertThrows(IllegalArgumentException.class, () -> new ConnectionPlan(plan.room(), plan.channel(),
                new ChannelEndpoint("other.bilibili.com", 443)));
    }

    private InitializationTask authenticated(FixtureRoomAccess access) {
        initializer.close();
        initializer = new ConnectionInitializer(LoopbackRooms.at(http, server.getAddress().getPort()),
                new ChannelDiscovery(http, (id, remaining) -> request(id)), Deadline.DEFAULT, clock::get,
                new ConnectionExecutors(), true, access);
        return initializer.start(new LiveConnectionRequest("https://live.bilibili.com/7?from=test", AUTHENTICATED),
                attempt, 0);
    }

    @Test void verifiedAliasUsesOnePublicRoomLookupAndNoGuestChannel() throws Exception {
        var access = new FixtureRoomAccess();
        var task = authenticated(access);
        assertEquals(0, roomCalls.get());
        clock.set(SECONDS.toNanos(29));
        access.validation.complete(access.identity);
        var plan = result(task);
        assertEquals(42, plan.room().roomId());
        assertEquals(new JoinIdentity.Authenticated(access.identity), plan.identity());
        assertEquals(1, roomCalls.get());
        assertEquals(1, access.lookups.get());
        assertEquals(0, channelCalls.get());
        assertThrows(LiveConnectionException.class, () -> RoomHandshake.anonymous(plan));
        assertFalse(plan.toString().contains(access.identity.sessionId().toString()));
    }

    @Test void deniedIdentityNeverRequestsChannelInformation() {
        roomResponse = ROOM.replace("\"uid\":99", "\"uid\":98");
        var access = new FixtureRoomAccess();
        access.validation.complete(access.identity);
        failed(authenticated(access), ROOM_NOT_OWNED);
        assertEquals(0, access.lookups.get());
        assertEquals(0, channelCalls.get());
    }

    @Test void cancellationWhileWaitingForIdentityNeverOpensARoom() {
        var access = new FixtureRoomAccess();
        var task = authenticated(access);
        assertTrue(task.cancel());
        access.validation.complete(access.identity);
        cancelled(task);
        assertEquals(0, roomCalls.get());
    }

    @Test
    void loginRequiredDoesNotFallBackToAnonymous() {
        failed(initializer.start(new LiveConnectionRequest("7", AUTHENTICATED), attempt, 0), LOGIN_REQUIRED);
        assertEquals(0, roomCalls.get());
        assertTrue(phases.isEmpty());
    }

    @Test
    void roomFailureStopsBeforeChannelPreparation() {
        roomResponse = "{\"code\":60004}";
        failed(initializer.start(GUEST, attempt, 0), ROOM_NOT_FOUND);
        assertEquals(0, channelCalls.get());
        assertEquals(List.of(RESOLVING_ROOM), phases);
    }

    @Test
    void cancellationBeforeDispatchPreventsNetworkWork() throws Exception {
        initializer.dispatch(() -> {
            entered.countDown();
            awaitRelease();
        });
        assertTrue(entered.await(3, SECONDS));
        var task = initializer.start(GUEST, attempt, 0);
        assertTrue(task.cancel());
        assertFalse(task.cancel());
        release.countDown();
        cancelled(task);
        assertEquals(0, roomCalls.get());
        assertTrue(phases.isEmpty());
    }

    @Test
    void cancellingBlockedRoomAllowsReplacement() throws Exception {
        stall = "/room";
        var task = initializer.start(GUEST, attempt, 0);
        assertTrue(entered.await(3, SECONDS));
        assertThrows(IllegalStateException.class, () -> initializer.start(GUEST, attempt, 0));
        assertTrue(task.cancel());
        cancelled(task);
        var next = new LiveSession(LivePlatform.BILIBILI, this);
        var replacement = initializer.start(GUEST, next.start(), 0);
        release.countDown();
        assertEquals(42, result(replacement).room().roomId());
        assertEquals(1, channelCalls.get());
    }

    @Test
    void cancellationBetweenStagesPreventsSecondRequest() throws Exception {
        hook = phase -> {
            if (phase == PREPARING_CHANNEL) {
                entered.countDown();
                awaitRelease();
            }
        };
        var task = initializer.start(GUEST, attempt, 0);
        assertTrue(entered.await(3, SECONDS));
        assertTrue(task.cancel());
        release.countDown();
        cancelled(task);
        assertEquals(0, channelCalls.get());
    }

    @Test
    void closingDuringChannelRequestIsTerminalAndIdempotent() throws Exception {
        stall = "/channel";
        var task = initializer.start(GUEST, attempt, 0);
        assertTrue(entered.await(3, SECONDS));
        initializer.close();
        initializer.close();
        cancelled(task);
        assertThrows(IllegalStateException.class, () -> initializer.start(GUEST, attempt, 1));
    }

    @Test
    void lateResultIsDiscardedWhenSessionHasBeenInvalidated() throws Exception {
        stall = "/channel";
        var task = initializer.start(GUEST, attempt, 0);
        assertTrue(entered.await(3, SECONDS));
        initializer.dispatch(session::beginDisconnect);
        release.countDown();
        cancelled(task);
        assertEquals(ConnectionState.DISCONNECTING, session.state());
    }

    @Test
    void requestPreparationConsumesBudgetAndRetryGetsFreshTime() throws Exception {
        initializer.close();
        var preparations = new AtomicInteger();
        initializer = create((id, remaining) -> {
            if (preparations.incrementAndGet() == 1) clock.addAndGet(SECONDS.toNanos(30));
            return request(id);
        }, Deadline.DEFAULT);
        failed(initializer.start(GUEST, attempt, 0), TIMEOUT);
        assertEquals(0, channelCalls.get());
        var next = attempt.retry().orElseThrow();
        assertEquals("b.bilibili.com", result(initializer.start(GUEST, next, 1)).endpoint().host());
    }

    @Test
    void cancellationWinsAtTheFinalPublicationCheck() throws Exception {
        initializer.close();
        var serial = new AtomicReference<Thread>();
        hook = phase -> {
            if (phase == PREPARING_CHANNEL) serial.set(Thread.currentThread());
        };
        initializer = new ConnectionInitializer(LoopbackRooms.at(http, server.getAddress().getPort()),
                new ChannelDiscovery(http, (id, remaining) -> request(id)), Deadline.DEFAULT, () -> {
                    // The serial thread checks time again just before claiming the prepared plan.
                    if (Thread.currentThread() == serial.get() && channelCalls.get() == 1) {
                        entered.countDown();
                        awaitRelease();
                    }
                    return clock.get();
                });
        var task = initializer.start(GUEST, attempt, 0);
        assertTrue(entered.await(4, SECONDS));
        assertTrue(task.cancel());
        release.countDown();
        cancelled(task);
        assertFalse(session.firstJoin().toCompletableFuture().isDone());
    }

    @Test
    void deadlineIncludesTimeWaitingForDispatch() throws Exception {
        initializer.dispatch(() -> {
            entered.countDown();
            awaitRelease();
        });
        assertTrue(entered.await(3, SECONDS));
        var task = initializer.start(GUEST, attempt, 0);
        clock.addAndGet(SECONDS.toNanos(30));
        release.countDown();
        failed(task, TIMEOUT);
        assertTrue(phases.isEmpty());
        assertEquals(0, roomCalls.get());
    }

    @Test
    void refusesToPublishAfterAnAlreadyInvalidatedAttempt() {
        session.beginDisconnect();
        cancelled(initializer.start(GUEST, attempt, 0));
        assertEquals(0, roomCalls.get());
        assertTrue(phases.isEmpty());
    }

    @Test
    void watchdogStopsABlockedWorker() throws Exception {
        initializer.close();
        initializer = create((id, remaining) -> request(id), Duration.ofSeconds(1));
        stall = "/room";
        var task = initializer.start(GUEST, attempt, 0);
        assertTrue(entered.await(3, SECONDS));
        failed(task, TIMEOUT);
        assertEquals(0, channelCalls.get());
    }
}
