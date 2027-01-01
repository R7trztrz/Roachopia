package com.r7trztrz.roachopia.bilibili.auth.session;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.r7trztrz.roachopia.bilibili.auth.qr.QrPollingPolicy;
import com.r7trztrz.roachopia.core.live.auth.*;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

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
            if (rotated) cookies.accept(List.of("DedeUserID=44; Domain=bilibili.com; Path=/"), true);
            var root = JsonNodeFactory.instance.objectNode();
            root.putObject("data").put("isLogin", true).put("mid", uid)
                    .put("face", "https://i0.hdslb.com/bfs/face/synthetic.png");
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
    private final LoginCoordinator service = new LoginCoordinator(http,
            new QrPollingPolicy(Duration.ofMillis(12), Duration.ofSeconds(4)), now::get, this, null);

    @Override public void onStateChanged(UUID loginId, LoginSnapshot snapshot) {
        id.set(loginId);
        states.add(snapshot.state());
    }

    @Override public void onQrCode(UUID loginId, LoginQrCode code) { displays.incrementAndGet(); }

    @Override public void onIdentityUpdated(UUID loginId, LoginIdentity account) { updated.countDown(); }

    @Override public Optional<String> room(long owner) throws InterruptedException {
        roomGate.await(5, SECONDS);
        return Optional.of("3574161");
    }

    @Override public Optional<byte[]> avatar(URI uri) { return Optional.of(new byte[]{42}); }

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
}
