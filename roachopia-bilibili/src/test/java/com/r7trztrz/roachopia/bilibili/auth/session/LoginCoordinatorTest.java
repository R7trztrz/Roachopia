package com.r7trztrz.roachopia.bilibili.auth.session;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.r7trztrz.roachopia.bilibili.auth.qr.QrPollingPolicy;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomAccessPolicy;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomOwnership;
import com.r7trztrz.roachopia.bilibili.connection.ConnectionPlan;
import com.r7trztrz.roachopia.bilibili.connection.JoinIdentity;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.room.LoopbackRooms;
import com.r7trztrz.roachopia.bilibili.room.RoomInfo;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;
import com.r7trztrz.roachopia.core.live.auth.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import static com.r7trztrz.roachopia.core.live.LiveConnectionRequest.Mode.*;
import static com.r7trztrz.roachopia.core.live.auth.LoginState.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Synthetic replies drive the complete scan and identity flow. No real session or account is involved.
 *
 * @author Simon Tian
 */
@Timeout(12)
class LoginCoordinatorTest implements LoginListener, LoginCoordinator.Profiles {
    private final List<LoginState> states = new CopyOnWriteArrayList<>();
    private final CountDownLatch roomGate = new CountDownLatch(1);
    private final CountDownLatch updated = new CountDownLatch(1);
    private final AtomicLong now = new AtomicLong();
    private final AtomicInteger displays = new AtomicInteger();
    private final Queue<Integer> replies = new ConcurrentLinkedQueue<>();
    private final AtomicReference<UUID> id = new AtomicReference<>();
    private final AtomicInteger verification = new AtomicInteger();
    private final AtomicInteger polls = new AtomicInteger();
    private volatile boolean crossDeadline;
    private volatile boolean stallVerification;
    private volatile boolean omitSession;
    private volatile boolean rotated;
    private volatile boolean stallPoll;
    private volatile boolean lateAccount;
    private volatile boolean verificationRetry;
    private final List<SessionHealth> health = new CopyOnWriteArrayList<>();
    private final AtomicInteger roomQueries = new AtomicInteger();
    private final AtomicInteger avatarQueries = new AtomicInteger();
    private volatile boolean deny, deleted, signedOut, noAvatar;
    private volatile String nickname;
    private volatile String avatarName = "synthetic";
    private volatile long uid = 42;
    private volatile Duration budget;
    private final CountDownLatch started = new CountDownLatch(1);
    private final CountDownLatch gate = new CountDownLatch(1);
    private final LoginHttpClient http = new LoginHttpClient((request, timeout, cookies) -> {
        if (request.uri().equals(LoginEndpoint.GENERATE.uri)) {
            return QrChallengeDecoderTest.response(QrChallengeDecoderTest.URL, QrChallengeDecoderTest.KEY);
        }
        if (request.uri().equals(LoginEndpoint.ACCOUNT.uri)) {
            verification.incrementAndGet();
            budget = timeout;
            if (lateAccount) now.addAndGet(SECONDS.toNanos(4));
            if (verificationRetry && verification.get() == 1) {
                now.addAndGet(SECONDS.toNanos(1));
                throw BilibiliApiException.invalidResponse().withReason(LiveConnectionException.Reason.TIMEOUT);
            }
            if (stallVerification) {
                started.countDown();
                gate.await(5, SECONDS);
            }
            if (deleted) cookies.accept(List.of("SESSDATA=; Domain=bilibili.com; Path=/"), false);
            if (deny) throw BilibiliApiException.invalidResponse().withReason(LiveConnectionException.Reason.ACCESS_DENIED);
            if (rotated) cookies.accept(List.of("DedeUserID=44; Domain=bilibili.com; Path=/"), true);
            var root = JsonNodeFactory.instance.objectNode();
            var data = root.putObject("data").put("isLogin", !signedOut).put("mid", uid).put("uname", nickname);
            if (!noAvatar) data.put("face", "https://i0.hdslb.com/bfs/face/" + avatarName + ".png");
            return root;
        }
        if (!request.uri().getRawQuery().contains(QrChallengeDecoderTest.KEY)) throw new IllegalArgumentException();
        polls.incrementAndGet();
        if (crossDeadline) now.set(SECONDS.toNanos(181));
        int reply = replies.remove();
        if (stallPoll) {
            started.countDown();
            gate.await(4, SECONDS);
        }
        if (reply == -1) throw BilibiliApiException.invalidResponse().withReason(LiveConnectionException.Reason.NETWORK);
        if (reply == -2) throw BilibiliApiException.invalidResponse().withReason(LiveConnectionException.Reason.RATE_LIMITED);
        if (reply == 0 && !omitSession) {
            cookies.accept(List.of("SESSDATA=fixture; Domain=bilibili.com; Path=/",
                    "DedeUserID=42; Domain=bilibili.com; Path=/"), true);
        }
        var root = JsonNodeFactory.instance.objectNode();
        root.putObject("data").put("code", reply);
        return root;
    });
    private final AtomicInteger lookups = new AtomicInteger();
    private volatile RoomVerification.Lookup lookup = (input, remaining) ->
            new RoomInfo(Long.parseLong(input), 234, LiveRoomStatus.OFFLINE, OptionalLong.of(42));
    private final LoginCoordinator service = new LoginCoordinator(http,
            new QrPollingPolicy(Duration.ofMillis(12), Duration.ofSeconds(4)), now::get, this, null, (input, remaining) -> {
                lookups.incrementAndGet();
                return lookup.resolve(input, remaining);
            });

    @Override public void onStateChanged(UUID loginId, LoginSnapshot snapshot) {
        id.set(loginId);
        states.add(snapshot.state());
    }

    @Override public void onSessionHealthChanged(UUID id, SessionHealth next) { health.add(next); }

    @Override public void onQrCode(UUID loginId, LoginQrCode code) { displays.incrementAndGet(); }

    @Override public void onIdentityUpdated(UUID loginId, LoginIdentity account) { updated.countDown(); }

    private final RecordingClient client = new RecordingClient();
    private final BilibiliConnectionManager manager = new BilibiliConnectionManager(client, service, RoomAccessPolicy.PRODUCTION);
    private boolean missingRoom;

    @Override public Optional<String> room(long owner) throws InterruptedException {
        roomQueries.incrementAndGet();
        roomGate.await(5, SECONDS);
        return missingRoom ? Optional.empty() : Optional.of("3574161");
    }

    @Override public Optional<byte[]> avatar(URI uri) {
        avatarQueries.incrementAndGet();
        if (uri.getPath().contains("failed")) return Optional.empty();
        return Optional.of(new byte[]{(byte) (uri.getPath().contains("changed") ? 44 : 42)});
    }

    @AfterEach void close() {
        gate.countDown();
        roomGate.countDown();
        service.close();
    }

    private CompletableFuture<LoginIdentity> begin(Integer... codes) {
        replies.addAll(List.of(codes));
        return service.login(this).toCompletableFuture();
    }

    private static LoginException.Reason failure(CompletableFuture<?> result) {
        var error = assertThrows(ExecutionException.class, () -> result.get(5, SECONDS));
        return assertInstanceOf(LoginException.class, error.getCause()).reason();
    }

    private LoginDiagnostics stats() throws Exception {
        return service.diagnostics().toCompletableFuture().get(3, SECONDS);
    }

    @Test void deduplicatesStatesAndEnrichesOnlyAfterIdentityVerification() throws Exception {
        var result = begin(86101, 86090, 86090, 86101, 0).get(5, SECONDS);
        assertEquals(List.of(GENERATING_QR, WAITING_FOR_SCAN, WAITING_FOR_CONFIRMATION,
                WAITING_FOR_SCAN, VERIFYING, LOGGED_IN), states);
        assertEquals(2, displays.get());
        assertTrue(result.nickname().isEmpty());
        assertTrue(result.roomId().isEmpty());
        assertTrue(service.remaining(id.get()).isZero());
        assertTrue(stats().lookingUpRoom());
        roomGate.countDown();
        assertTrue(updated.await(3, SECONDS));
        assertEquals("3574161", service.snapshot().identity().orElseThrow().roomId().orElseThrow());
        assertEquals(1, stats().stateRegressions());
        assertEquals(5, stats().pollRequests());
        assertEquals(1, stats().confirmed());
        assertEquals(Duration.ofSeconds(4), budget);
        service.cancel().toCompletableFuture().get(2, SECONDS);
        assertEquals(LOGGED_IN, service.snapshot().state());
        service.logout().toCompletableFuture().get(2, SECONDS);
        assertEquals(LOGGED_OUT, service.snapshot().state());
        assertTrue(service.avatar(id.get()).isEmpty());
        assertEquals("42", begin(0).get(4, SECONDS).userId());
    }

    @Test void confirmationInFlightSurvivesLocalExpiry() throws Exception {
        crossDeadline = true;
        assertEquals("42", begin(0).get(5, SECONDS).userId());
        assertEquals(1, verification.get());
    }

    @ParameterizedTest
    @ValueSource(ints = {86101, 86090, 86038, 99})
    void noAdditionalPollAfterDeadline(int code) throws Exception {
        crossDeadline = true;
        assertEquals(LoginException.Reason.QR_EXPIRED, failure(begin(code)));
        assertEquals(1, polls.get());
        assertEquals(QR_EXPIRED, service.snapshot().state());
        assertEquals(1, stats().expired());
    }

    @Test void rejectsConflictingUidEvenIfVerificationResponseRotatesTheHint() {
        rotated = true;
        uid = 44;
        assertEquals(LoginException.Reason.IDENTITY_MISMATCH, failure(begin(0)));
        assertTrue(service.snapshot().identity().isEmpty());
    }

    @Test void absentSessionCannotAuthenticate() {
        omitSession = true;
        assertEquals(LoginException.Reason.ACCESS_DENIED, failure(begin(0)));
        assertEquals(0, verification.get());
    }

    @Test void verificationCancellationWinsAndAllowsReplacement() throws Exception {
        stallVerification = true;
        var first = begin(0);
        assertTrue(started.await(4, SECONDS));
        var old = id.get();
        service.cancel().toCompletableFuture().get(2, SECONDS);
        assertEquals(LOGGED_OUT, service.snapshot().state());
        assertInstanceOf(CancellationException.class, assertThrows(ExecutionException.class,
                () -> first.get(2, SECONDS)).getCause());
        stallVerification = false;
        begin(0).get(4, SECONDS);
        assertNotEquals(old, id.get());
        assertTrue(service.avatar(old).isEmpty());
    }

    @Test void unknownReplyStopsWithoutRetry() throws Exception {
        assertEquals(LoginException.Reason.PROTOCOL, failure(begin(77)));
        assertEquals(1, stats().unknownStatuses());
        assertEquals(0, stats().retries());
    }

    @Test void expiresImmediatelyWhenTheProviderSaysSo() {
        assertEquals(LoginException.Reason.QR_EXPIRED, failure(begin(86038)));
        assertEquals(QR_EXPIRED, service.snapshot().state());
    }

    @Test void retryCounterResetsOnEachValidResponse() throws Exception {
        begin(-1, -1, -1, 86101, -1, 0).get(5, SECONDS);
        assertEquals(4, stats().retries());
        assertEquals(6, polls.get());
    }

    @Test void stopsAfterThreeAdditionalAttempts() throws Exception {
        assertEquals(LoginException.Reason.NETWORK, failure(begin(-1, -1, -1, -1)));
        assertEquals(3, stats().retries());
        assertEquals(4, polls.get());
    }

    @Test void rateLimitIsTerminal() throws Exception {
        assertEquals(LoginException.Reason.RATE_LIMITED, failure(begin(-2)));
        assertEquals(0, stats().retries());
    }

    @Test void verificationUsesRemainingBudgetAndNoNewQr() throws Exception {
        verificationRetry = true;
        begin(0).get(4, SECONDS);
        assertEquals(2, verification.get());
        assertEquals(Duration.ofSeconds(3), budget);
        assertEquals(1, displays.get());
        assertEquals(1, stats().retries());
    }

    @Test void lateVerificationCannotPublishIdentity() {
        lateAccount = true;
        assertEquals(LoginException.Reason.TIMEOUT, failure(begin(0)));
        assertTrue(service.snapshot().identity().isEmpty());
    }

    @Test void refreshDiscardsAnOutstandingConfirmation() throws Exception {
        stallPoll = true;
        var old = begin(0, 0);
        assertTrue(started.await(4, SECONDS));
        UUID previous = id.get();
        stallPoll = false;
        var replacement = service.refresh(this).toCompletableFuture();
        assertInstanceOf(CancellationException.class, assertThrows(ExecutionException.class,
                () -> old.get(2, SECONDS)).getCause());
        replacement.get(4, SECONDS);
        assertNotEquals(previous, id.get());
        assertEquals(1, verification.get());
        assertEquals(1, stats().confirmed());
        assertTrue(stats().discardedResults() > 0);
    }

    private SessionDiagnostics sessionStats() throws Exception {
        return service.sessionDiagnostics().toCompletableFuture().get(2, SECONDS).orElseThrow();
    }

    private void awaitProfile() throws Exception {
        long until = System.nanoTime() + SECONDS.toNanos(3);
        while (System.nanoTime() < until) {
            var data = stats();
            if (!data.lookingUpRoom() && !data.loadingAvatar()) return;
            Thread.sleep(5);
        }
        fail("Profile work did not finish");
    }

    @Test void blankLoginWaitsForSuggestionAndDisconnectRequiresFreshQr() throws Exception {
        roomGate.countDown();
        replies.add(0);
        var first = manager.connect("", AUTHENTICATED, this, client).toCompletableFuture().get();
        assertEquals("3574161", first.roomId());
        manager.disconnect().toCompletableFuture().get();
        assertEquals(LOGGED_OUT, service.snapshot().state());
        replies.add(0);
        manager.connect("", AUTHENTICATED, this, client).toCompletableFuture().get();
        assertEquals(2, displays.get());
        manager.connect("3574161", ANONYMOUS, this, client).toCompletableFuture().get();
        assertEquals(LOGGED_OUT, service.snapshot().state());
        assertEquals(List.of("AUTHENTICATED/3574161", "stop", "AUTHENTICATED/3574161", "stop",
                "ANONYMOUS/3574161"), client.calls);
    }

    @Test void missingSuggestionAllowsManualEntryWithoutRescanning() throws Exception {
        missingRoom = true;
        roomGate.countDown();
        replies.add(0);
        var first = manager.connect("", AUTHENTICATED, this, client).toCompletableFuture();
        assertInstanceOf(IllegalArgumentException.class, assertThrows(ExecutionException.class, first::get).getCause());
        assertTrue(client.calls.isEmpty());
        manager.connect("7", AUTHENTICATED, this, client).toCompletableFuture().get();
        assertEquals(1, displays.get());
    }

    @Test void failedPreflightKeepsGuestAndLoginUntilUserSelectsOwnRoom() throws Exception {
        roomGate.countDown();
        manager.connect("7", ANONYMOUS, this, client).toCompletableFuture().get();
        replies.add(0);
        lookup = (number, left) -> new RoomInfo(7, 234, LiveRoomStatus.LIVE, OptionalLong.of(43));
        var denied = manager.connect("7", AUTHENTICATED, this, client).toCompletableFuture();
        var cause = assertThrows(ExecutionException.class, denied::get).getCause();
        assertEquals(LiveConnectionException.Reason.ROOM_NOT_OWNED,
                assertInstanceOf(LiveConnectionException.class, cause).reason());
        assertEquals(LOGGED_IN, service.snapshot().state());
        assertEquals(List.of("ANONYMOUS/7"), client.calls);
        lookup = (number, left) -> new RoomInfo(3574161, 3574161, LiveRoomStatus.LIVE, OptionalLong.of(42));
        manager.connect("", AUTHENTICATED, this, client).toCompletableFuture().get();
        assertEquals(List.of("ANONYMOUS/7", "stop", "AUTHENTICATED/3574161"), client.calls);
    }

    @Test void disconnectQueuedBeforeQrStartsCannotLeaveANewChallengeRunning() throws Exception {
        var serial = new ScheduledThreadPoolExecutor(1);
        serial.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        var blocker = new CountDownLatch(1);
        serial.execute(() -> {
            try {
                blocker.await(3, SECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
        try (var auth = new LoginCoordinator(http, QrPollingPolicy.DEFAULT, now::get, this, serial)) {
            var actions = new BilibiliConnectionManager(client, auth, RoomAccessPolicy.PRODUCTION);
            var pending = actions.connect("7", AUTHENTICATED, this, client).toCompletableFuture();
            var stopped = actions.disconnect().toCompletableFuture();
            blocker.countDown();
            stopped.get(3, SECONDS);
            // A second dispatch barrier observes any task enqueued during the first one.
            serial.submit(() -> {}).get(3, SECONDS);
            serial.submit(() -> {}).get(3, SECONDS);
            assertTrue(pending.isCompletedExceptionally());
            assertEquals(LOGGED_OUT, auth.snapshot().state());
            assertTrue(client.calls.isEmpty());
        } finally {
            blocker.countDown();
            serial.submit(() -> {}).get(3, SECONDS);
            serial.shutdown();
            assertTrue(serial.awaitTermination(3, SECONDS));
        }
    }

    @Test void twentyGuestLoginCyclesKeepOnlyTheLatestIdentity() throws Exception {
        roomGate.countDown();
        manager.connect("7", ANONYMOUS, this, client).toCompletableFuture().get(3, SECONDS);
        var logins = new HashSet<UUID>();
        for (int cycle = 0; cycle < 20; cycle++) {
            replies.add(0);
            var signed = manager.connect("7", AUTHENTICATED, this, client).toCompletableFuture().get(3, SECONDS);
            assertEquals(AUTHENTICATED, signed.mode());
            assertTrue(logins.add(id.get()));
            assertEquals(LOGGED_IN, service.snapshot().state());
            var guest = manager.connect("7", ANONYMOUS, this, client).toCompletableFuture().get(3, SECONDS);
            assertEquals(ANONYMOUS, guest.mode());
            assertEquals(LOGGED_OUT, service.snapshot().state());
            assertTrue(service.sessionDiagnostics().toCompletableFuture().get(3, SECONDS).isEmpty());
        }
        assertEquals(20, lookups.get());
        assertEquals(40, Collections.frequency(client.calls, "stop"));
        assertEquals(20, Collections.frequency(client.calls, "AUTHENTICATED/234"));
        assertEquals(21, Collections.frequency(client.calls, "ANONYMOUS/7"));
    }

    @Test void refreshingTheQrKeepsTheRequestedGuestUpgrade() throws Exception {
        roomGate.countDown();
        manager.connect("7", ANONYMOUS, this, client).toCompletableFuture().get();
        stallPoll = true;
        replies.add(0);
        var upgrade = manager.connect("7", AUTHENTICATED, this, client).toCompletableFuture();
        assertTrue(started.await(3, SECONDS));
        stallPoll = false;
        replies.add(0);
        service.refresh(this).toCompletableFuture().get(3, SECONDS);
        assertEquals("234", upgrade.get(3, SECONDS).roomId());
        assertEquals(List.of("ANONYMOUS/7", "stop", "AUTHENTICATED/234"), client.calls);
    }

    @Test void cancellationDuringQrDoesNotInterruptGuest() throws Exception {
        manager.connect("7", ANONYMOUS, this, client).toCompletableFuture().get();
        stallPoll = true;
        replies.add(0);
        var pending = manager.connect("7", AUTHENTICATED, this, client).toCompletableFuture();
        assertTrue(started.await(3, SECONDS));
        service.cancel().toCompletableFuture().get();
        assertThrows(ExecutionException.class, pending::get);
        assertEquals(List.of("ANONYMOUS/7"), client.calls);
    }

    @Test void aLatePreflightCannotConnectAfterExplicitDisconnect() throws Exception {
        roomGate.countDown();
        manager.connect("7", ANONYMOUS, this, client).toCompletableFuture().get();
        replies.add(0);
        lookup = (input, budget) -> {
            started.countDown();
            try {
                gate.await(3, SECONDS);
            } catch (InterruptedException cancelled) {
                // Model a late successful response from a cancelled request.
            }
            return new RoomInfo(7, 234, LiveRoomStatus.LIVE, OptionalLong.of(42));
        };
        var upgrade = manager.connect("7", AUTHENTICATED, this, client).toCompletableFuture();
        assertTrue(started.await(3, SECONDS));
        assertEquals(List.of("ANONYMOUS/7"), client.calls);
        manager.disconnect().toCompletableFuture().get();
        gate.countDown();
        assertTrue(upgrade.isCompletedExceptionally());
        assertEquals(List.of("ANONYMOUS/7", "stop"), client.calls);
    }

    @Test void developmentCanSwitchToAnotherPublicRoom() throws Exception {
        var dev = new BilibiliConnectionManager(client, service, RoomAccessPolicy.DEVELOPMENT);
        roomGate.countDown();
        dev.connect("7", ANONYMOUS, this, client).toCompletableFuture().get();
        replies.add(0);
        lookup = (input, budget) -> new RoomInfo(7, 234, LiveRoomStatus.OFFLINE, OptionalLong.of(43));
        dev.connect("7", AUTHENTICATED, this, client).toCompletableFuture().get();
        assertEquals(List.of("ANONYMOUS/7", "stop", "AUTHENTICATED/234"), client.calls);
    }

    @Test void failureAfterDisconnectDoesNotReopenTheGuestSocket() throws Exception {
        roomGate.countDown();
        manager.connect("7", ANONYMOUS, this, client).toCompletableFuture().get();
        replies.add(0);
        client.refuse = true;
        var failed = manager.connect("7", AUTHENTICATED, this, client).toCompletableFuture();
        assertThrows(ExecutionException.class, failed::get);
        assertEquals(List.of("ANONYMOUS/7", "stop", "AUTHENTICATED/234"), client.calls);
    }

    @Test void confirmedChannelLogoutInvalidatesTheVerifiedSession() throws Exception {
        roomGate.countDown();
        begin(0).get();
        var channels = new AuthenticatedChannelDiscovery((number, time) ->
                HttpRequest.newBuilder(URI.create(LoginEndpoint.CHANNEL.uri + "?id=" + number)).build(),
                (request, timeout, sink) -> {
                    sink.accept(List.of("SESSDATA=; Max-Age=0; Path=/; Domain=bilibili.com"), true);
                    return JsonNodeFactory.instance.objectNode();
                });
        var access = service.roomAccess(RoomAccessPolicy.PRODUCTION, channels);
        var identity = access.requireIdentity().toCompletableFuture().get();
        var room = new RoomInfo(7, 42, LiveRoomStatus.LIVE, OptionalLong.of(42));
        assertEquals(LiveConnectionException.Reason.LOGIN_EXPIRED,
                assertThrows(LiveConnectionException.class, () ->
                        access.resolveChannel(identity, room, () -> Duration.ofSeconds(3))).reason());
        assertEquals(SessionHealth.EXPIRED, sessionStats().health());
        assertEquals(SESSION_EXPIRED, service.snapshot().state());
        assertTrue(service.snapshot().identity().isEmpty());
    }

    @Test void connectionAccessIsBoundToOneLoginAndItsPolicy() throws Exception {
        var access = service.roomAccess(RoomAccessPolicy.PRODUCTION);
        var dev = service.roomAccess(RoomAccessPolicy.DEVELOPMENT);
        var loggedOut = assertThrows(ExecutionException.class, () -> access.requireIdentity().toCompletableFuture().get());
        assertEquals(LiveConnectionException.Reason.LOGIN_REQUIRED,
                assertInstanceOf(LiveConnectionException.class, loggedOut.getCause()).reason());
        roomGate.countDown();
        begin(0).get();
        var identity = access.requireIdentity().toCompletableFuture().get();
        var owned = new RoomInfo(1, 2, LiveRoomStatus.OFFLINE, OptionalLong.of(42));
        var other = new RoomInfo(1, 2, LiveRoomStatus.LIVE, OptionalLong.of(43));
        var unknown = new RoomInfo(1, 2, LiveRoomStatus.LIVE, OptionalLong.empty());
        access.authorize(identity, owned);
        var guest = LoopbackRooms.plan();
        var plan = new ConnectionPlan(
                new RoomInfo(1, 42, LiveRoomStatus.OFFLINE, OptionalLong.of(42)), guest.channel(), guest.endpoint(),
                new JoinIdentity.Authenticated(identity));
        assertTrue(access.joinPacket(plan).length > 16);
        assertThrows(LiveConnectionException.class, () -> access.joinPacket(guest));
        assertEquals(LiveConnectionException.Reason.ROOM_NOT_OWNED,
                assertThrows(LiveConnectionException.class, () -> access.authorize(identity, other)).reason());
        assertEquals(LiveConnectionException.Reason.ROOM_OWNERSHIP_UNKNOWN,
                assertThrows(LiveConnectionException.class, () -> access.authorize(identity, unknown)).reason());
        dev.authorize(identity, other);
        dev.authorize(identity, unknown);
        assertEquals(1, verification.get());
        assertEquals(0, lookups.get());
        service.logout().toCompletableFuture().get();
        begin(0).get();
        assertEquals(LiveConnectionException.Reason.LOGIN_EXPIRED,
                assertThrows(LiveConnectionException.class, () -> access.authorize(identity, owned)).reason());
        assertThrows(LiveConnectionException.class, () -> access.joinPacket(plan));
        access.authorize(access.requireIdentity().toCompletableFuture().get(), owned);
    }

    private LiveConnectionException.Reason roomFailure() {
        var check = service.verifyRoom("1").toCompletableFuture();
        var error = assertThrows(ExecutionException.class, () -> check.get(3, SECONDS));
        return assertInstanceOf(LiveConnectionException.class, error.getCause()).reason();
    }

    @Test void freshIdentityIsReusedButEveryRoomIsQueried() throws Exception {
        assertEquals(LiveConnectionException.Reason.LOGIN_REQUIRED, roomFailure());
        roomGate.countDown();
        begin(0).get(3, SECONDS);
        var owned = service.verifyRoom("https://live.bilibili.com/1?x=2").toCompletableFuture().get(3, SECONDS);
        assertEquals(id.get(), owned.sessionId());
        assertEquals(RoomOwnership.OWNED, owned.ownership());
        lookup = (input, left) -> new RoomInfo(1, 234, LiveRoomStatus.LIVE, OptionalLong.of(43));
        assertEquals(RoomOwnership.OTHER_OWNER, service.verifyRoom("1").toCompletableFuture().get().ownership());
        lookup = (input, left) -> new RoomInfo(1, 234, LiveRoomStatus.LIVE, OptionalLong.empty());
        assertEquals(RoomOwnership.UNKNOWN, service.verifyRoom("1").toCompletableFuture().get().ownership());
        lookup = (input, left) -> {
            if (left.compareTo(Duration.ofSeconds(12)) > 0) throw new IllegalStateException();
            throw BilibiliApiException.invalidResponse().withReason(LiveConnectionException.Reason.ACCESS_DENIED);
        };
        assertEquals(LiveConnectionException.Reason.ACCESS_DENIED, roomFailure());
        var stats = service.roomDiagnostics().toCompletableFuture().get();
        assertEquals(4, stats.attempts());
        assertEquals(1, stats.owned());
        assertEquals(1, stats.others());
        assertEquals(1, stats.unknown());
        assertEquals(1, stats.failures());
        assertEquals(1, verification.get());
    }

    @Test void identityExpiryDuringLookupDiscardsTheRoom() throws Exception {
        roomGate.countDown();
        begin(0).get();
        lookup = (input, left) -> {
            started.countDown();
            gate.await(3, SECONDS);
            return new RoomInfo(1, 234, LiveRoomStatus.LIVE, OptionalLong.of(42));
        };
        var result = service.verifyRoom("1").toCompletableFuture();
        assertTrue(started.await(2, SECONDS));
        signedOut = true;
        var validation = service.validateNow().toCompletableFuture();
        assertEquals(SessionHealth.CHECKING, sessionStats().health());
        gate.countDown();
        var error = assertThrows(ExecutionException.class, () -> result.get(3, SECONDS));
        assertEquals(LiveConnectionException.Reason.LOGIN_EXPIRED,
                assertInstanceOf(LiveConnectionException.class, error.getCause()).reason());
        assertEquals(SessionValidationResult.SIGNED_OUT, validation.get(3, SECONDS));
        assertEquals(0, service.roomDiagnostics().toCompletableFuture().get().owned());
    }

    @Test void roomVerificationJoinsAnActiveCheck() throws Exception {
        roomGate.countDown();
        begin(0).get();
        stallVerification = true;
        service.validateNow();
        assertTrue(started.await(2, SECONDS));
        var result = service.verifyRoom("1").toCompletableFuture();
        assertEquals(1, sessionStats().mergedRequests());
        assertEquals(0, lookups.get());
        gate.countDown();
        assertEquals(RoomOwnership.OWNED, result.get(3, SECONDS).ownership());
        assertEquals(2, verification.get());
    }

    @Test void degradedIdentityMustRecoverBeforeAnyRoomLookup() throws Exception {
        roomGate.countDown();
        begin(0).get();
        deny = true;
        service.validateNow().toCompletableFuture().get();
        assertEquals(LiveConnectionException.Reason.LOGIN_UNVERIFIED, roomFailure());
        assertEquals(0, lookups.get());
        deny = false;
        assertEquals(RoomOwnership.OWNED, service.verifyRoom("1").toCompletableFuture().get().ownership());
        deny = true;
        service.validateNow().toCompletableFuture().get();
        deny = false;
        signedOut = true;
        assertEquals(LiveConnectionException.Reason.LOGIN_EXPIRED, roomFailure());
        assertEquals(1, lookups.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancel", "replace", "logout"})
    void staleLookupCannotPublishAfterCancellation(String action) throws Exception {
        roomGate.countDown();
        begin(0).get();
        var original = id.get();
        lookup = (input, left) -> {
            if (input.equals("1")) {
                started.countDown();
                try {
                    gate.await(3, SECONDS);
                } catch (InterruptedException ignored) {
                    // Model a transport delivering a response despite cancellation.
                }
            }
            return new RoomInfo(Long.parseLong(input), 234, LiveRoomStatus.LIVE, OptionalLong.of(42));
        };
        var first = service.verifyRoom("1").toCompletableFuture();
        assertTrue(started.await(2, SECONDS));
        switch (action) {
            case "cancel" -> service.cancelRoomVerification().toCompletableFuture().get();
            case "logout" -> {
                service.logout().toCompletableFuture().get();
                begin(0).get();
                assertNotEquals(original, id.get());
            }
        }
        var next = service.verifyRoom("2").toCompletableFuture().get(3, SECONDS);
        assertEquals(id.get(), next.sessionId());
        assertTrue(first.isCompletedExceptionally());
        var stats = service.roomDiagnostics().toCompletableFuture().get();
        assertEquals(1, stats.cancellations());
        assertEquals(1, stats.lateResults());
        assertEquals(1, stats.owned());
    }

    @Test void successfulLoginIsTheFirstCheckAndManualChecksMerge() throws Exception {
        roomGate.countDown();
        begin(0).get(3, SECONDS);
        awaitProfile();
        var login = id.get();
        var initial = sessionStats();
        assertEquals(login, initial.loginId());
        assertEquals(1, initial.successes());
        assertEquals(initial.lastSuccess().plusSeconds(600), initial.nextCheck().orElseThrow());
        assertEquals(1, verification.get());
        stallVerification = true;
        var first = service.validateNow().toCompletableFuture();
        assertTrue(started.await(2, SECONDS));
        var second = service.refreshProfile().toCompletableFuture();
        assertEquals(1, sessionStats().mergedRequests());
        assertEquals(LOGGED_IN, service.snapshot().state());
        gate.countDown();
        assertEquals(SessionValidationResult.VALID, first.get(2, SECONDS));
        assertEquals(first.join(), second.get(2, SECONDS));
        awaitProfile();
        assertEquals(2, verification.get());
        assertEquals(2, roomQueries.get());
        assertEquals(1, avatarQueries.get());
        assertEquals(List.of(SessionHealth.HEALTHY, SessionHealth.CHECKING, SessionHealth.HEALTHY), health);
        assertEquals(1, Collections.frequency(states, LOGGED_IN));
    }

    @Test void unconfirmedRefusalRetainsIdentityAndAllowsRecovery() throws Exception {
        begin(0).get(3, SECONDS);
        deny = true;
        assertEquals(SessionValidationResult.ACCESS_DENIED, service.validateNow().toCompletableFuture().get(3, SECONDS));
        assertEquals(SessionHealth.DEGRADED, sessionStats().health());
        assertEquals(LOGGED_IN, service.snapshot().state());
        deny = false;
        assertEquals(SessionValidationResult.VALID, service.validateNow().toCompletableFuture().get(3, SECONDS));
        assertEquals(SessionHealth.HEALTHY, sessionStats().health());
        assertEquals(0, sessionStats().consecutiveFailures());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SIGNED_OUT", "CREDENTIALS_MISSING", "IDENTITY_MISMATCH"})
    void invalidationClearsIdentityAndNeverStartsAnotherLogin(String reason) throws Exception {
        roomGate.countDown();
        begin(0).get(3, SECONDS);
        awaitProfile();
        signedOut = reason.equals("SIGNED_OUT");
        deleted = deny = reason.equals("CREDENTIALS_MISSING");
        if (reason.equals("IDENTITY_MISMATCH")) uid = 55;
        var result = service.validateNow().toCompletableFuture().get(3, SECONDS);
        assertEquals(reason, result.name());
        assertEquals(SESSION_EXPIRED, service.snapshot().state());
        assertTrue(service.snapshot().identity().isEmpty());
        assertTrue(service.avatar(id.get()).isEmpty());
        assertEquals(SessionHealth.EXPIRED, sessionStats().health());
        assertEquals(result, sessionStats().lastFailure().orElseThrow());
        assertEquals(1, displays.get());
        assertEquals(1, sessionStats().expirations());
        assertTrue(sessionStats().nextCheck().isEmpty());
        assertThrows(ExecutionException.class, () -> service.validateNow().toCompletableFuture().get(2, SECONDS));
    }

    @Test void updateKeepsMissingFieldsAndReplacesAvatarOnlyAfterSuccessfulDownload() throws Exception {
        roomGate.countDown();
        nickname = "first";
        begin(0).get(3, SECONDS);
        awaitProfile();
        var login = id.get();
        nickname = null;
        noAvatar = true;
        service.validateNow().toCompletableFuture().get(2, SECONDS);
        assertEquals("first", service.snapshot().identity().orElseThrow().nickname().orElseThrow());
        noAvatar = false;
        nickname = "next";
        avatarName = "failed";
        service.validateNow().toCompletableFuture().get(2, SECONDS);
        awaitProfile();
        assertEquals(42, service.avatar(login).orElseThrow()[0]);
        assertEquals(1, service.avatarVersion(login));
        avatarName = "changed";
        service.validateNow().toCompletableFuture().get(2, SECONDS);
        awaitProfile();
        assertEquals(44, service.avatar(login).orElseThrow()[0]);
        assertEquals(2, service.avatarVersion(login));
        assertEquals(1, roomQueries.get());
        assertEquals("next", service.snapshot().identity().orElseThrow().nickname().orElseThrow());
        assertEquals(login, id.get());
    }

    @Test void logoutCancelsValidationAndIgnoresOldWorker() throws Exception {
        begin(0).get(3, SECONDS);
        stallVerification = true;
        var validation = service.validateNow().toCompletableFuture();
        assertTrue(started.await(2, SECONDS));
        service.logout().toCompletableFuture().get(2, SECONDS);
        assertTrue(validation.isCompletedExceptionally());
        assertTrue(service.sessionDiagnostics().toCompletableFuture().get(2, SECONDS).isEmpty());
        assertEquals(LOGGED_OUT, service.snapshot().state());
        stallVerification = false;
        var previous = id.get();
        begin(0).get(3, SECONDS);
        assertNotEquals(previous, id.get());
        assertEquals(1, sessionStats().successes());
    }
}
