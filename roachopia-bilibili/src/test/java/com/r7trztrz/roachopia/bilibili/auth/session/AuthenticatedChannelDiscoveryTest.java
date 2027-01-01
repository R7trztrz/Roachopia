package com.r7trztrz.roachopia.bilibili.auth.session;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import org.junit.jupiter.api.*;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Synthetic transport checks target scope, fresh tokens, cancellation and the remaining budget.
 *
 * @author Simon Tian
 */
class AuthenticatedChannelDiscoveryTest {
    private final LoginCredentials credentials = new LoginCredentials();
    private static final String PATH = "; Domain=bilibili.com; Path=/; Secure";

    @BeforeEach void setup() {
        credentials.receive(LoginEndpoint.POLL, List.of("SESSDATA=fixture" + PATH, "bili_jct=excluded" + PATH,
                "sid=excluded" + PATH, "DedeUserID=42" + PATH, "buvid3=device" + PATH), true);
    }

    @AfterEach void close() { credentials.close(); }

    private static HttpRequest request(long id) {
        return HttpRequest.newBuilder(URI.create(LoginEndpoint.CHANNEL.uri + "?id=" + id)).GET().build();
    }

    @Test void freshTokenAndRestrictedCookiesPerAttempt() throws Exception {
        var calls = new AtomicInteger();
        var discovery = new AuthenticatedChannelDiscovery((room, left) -> request(room), (request, timeout, sink) -> {
            assertEquals("id=234", request.uri().getQuery());
            assertEquals("SESSDATA=fixture; DedeUserID=42; buvid3=device",
                    request.headers().firstValue("Cookie").orElseThrow());
            assertEquals(Duration.ofSeconds(calls.get() == 0 ? 12 : 2), timeout);
            var root = JsonNodeFactory.instance.objectNode();
            var data = root.putObject("data").put("token", "fixture" + calls.incrementAndGet());
            data.putArray("host_list").addObject().put("host", "example.bilibili.com").put("wss_port", 443);
            return root;
        });
        var first = discovery.resolve(credentials, "42", 234, () -> Duration.ofSeconds(30));
        var next = discovery.resolve(credentials, "42", 234, () -> Duration.ofSeconds(2));
        assertNotEquals(first.token(), next.token());
        assertEquals(234, next.roomId());
        assertFalse(first.toString().contains("fixture"));
    }

    @Test void wrongTargetAndHostOnlyCookiesCannotAuthorizeAChannel() {
        for (var url : List.of("https://other.invalid/?id=234", LoginEndpoint.CHANNEL.uri + "/other?id=234",
                "http://api.live.bilibili.com/xlive/web-room/v1/index/getDanmuInfo?id=234")) {
            assertThrows(LoginException.class, () -> credentials.beginChannel(
                    HttpRequest.newBuilder(URI.create(url)).build(), "42"));
        }
        try (var restricted = new LoginCredentials()) {
            restricted.receive(LoginEndpoint.ACCOUNT, List.of("SESSDATA=fixture; Path=/"), true);
            assertThrows(LiveConnectionException.class, () -> restricted.beginChannel(request(234), "42"));
        }
    }

    @Test void conflictingChannelHintCannotReplaceTheAccount() {
        var discovery = new AuthenticatedChannelDiscovery((room, left) -> request(room), (request, timeout, sink) -> {
            sink.accept(List.of("DedeUserID=43; Path=/"), true);
            return JsonNodeFactory.instance.objectNode();
        });
        var error = assertThrows(LoginException.class, () ->
                discovery.resolve(credentials, "42", 234, () -> Duration.ofSeconds(3)));
        assertEquals(LoginException.Reason.IDENTITY_MISMATCH, error.reason());
        credentials.checkIdentity("42");
    }

    @Test void logoutInterruptsInFlightChannelAndRejectsLateSuccess() throws Exception {
        var started = new CountDownLatch(1);
        var gate = new CountDownLatch(1);
        var discovery = new AuthenticatedChannelDiscovery((room, left) -> request(room), (request, timeout, sink) -> {
            started.countDown();
            try {
                gate.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException cancelled) {
                // Simulate a provider returning data despite interruption.
            }
            return JsonNodeFactory.instance.objectNode();
        });
        var worker = Executors.newSingleThreadExecutor();
        try {
            var result = worker.submit(() -> discovery.resolve(credentials, "42", 234, () -> Duration.ofSeconds(3)));
            assertTrue(started.await(2, TimeUnit.SECONDS));
            credentials.close();
            var error = assertThrows(ExecutionException.class, () -> result.get(2, TimeUnit.SECONDS));
            assertInstanceOf(CancellationException.class, error.getCause());
        } finally {
            gate.countDown();
            worker.shutdownNow();
        }
    }

    @Test void deletionDuringDiscoveryDiscardsTheResponse() {
        var discovery = new AuthenticatedChannelDiscovery((room, left) -> request(room), (request, timeout, sink) -> {
            sink.accept(List.of("SESSDATA=; Max-Age=0" + PATH), true);
            return JsonNodeFactory.instance.objectNode();
        });
        var error = assertThrows(LiveConnectionException.class, () ->
                discovery.resolve(credentials, "42", 234, () -> Duration.ofSeconds(3)));
        assertEquals(LiveConnectionException.Reason.LOGIN_EXPIRED, error.reason());
    }
}
