package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.SessionValidationResult;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

import static com.r7trztrz.roachopia.bilibili.auth.session.LoginEndpoint.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Route synthetic login traffic to a local server without enabling configurable production URLs.
 *
 * @author Simon Tian
 */
@Timeout(10)
class LoginHttpClientTest {
    private final LoginCredentials credentials = new LoginCredentials();
    private final List<String> cookies = new CopyOnWriteArrayList<>();
    private final BilibiliHttpClient http = new BilibiliHttpClient();
    private HttpServer server;
    private URI local;
    private LoginHttpClient login;
    private volatile String body = "{\"code\":0}";
    private volatile int status = 200;
    private final CountDownLatch received = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private volatile boolean stall;
    private volatile List<String> headers = List.of();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        local = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/test");
        server.createContext("/", exchange -> {
            try (exchange) {
                received.countDown();
                if (stall) {
                    try {
                        if (!release.await(5, SECONDS)) return;
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                cookies.add(exchange.getRequestHeaders().getFirst("Cookie"));
                for (var header : headers) exchange.getResponseHeaders().add("Set-Cookie", header);
                if (status == 302) exchange.getResponseHeaders().add("Location", local.resolve("/other").toString());
                byte[] bytes = body.getBytes(UTF_8);
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        login = new LoginHttpClient((request, timeout, sink) ->
                http.loginGet(HttpRequest.newBuilder(request, (n, v) -> true).uri(local).build(), timeout, sink));
    }

    @AfterEach
    void stop() {
        credentials.close();
        release.countDown();
        server.stop(0);
    }

    @Test
    void onlyExplicitLogoutEvidenceExpiresTheSession() throws Exception {
        headers = List.of("SESSDATA=fixture; Domain=bilibili.com; Path=/; Secure");
        login.poll("fixture", credentials);
        headers = List.of();
        var verifier = new AccountVerifier(login);
        var timeout = Duration.ofSeconds(3);
        status = 403;
        assertEquals(SessionValidationResult.ACCESS_DENIED, verifier.revalidate(credentials, "42", timeout).result());
        status = 429;
        assertEquals(SessionValidationResult.RATE_LIMITED, verifier.revalidate(credentials, "42", timeout).result());
        status = 200;
        assertEquals(SessionValidationResult.PROTOCOL, verifier.revalidate(credentials, "42", timeout).result());
        body = "{\"code\":-101}";
        assertEquals(SessionValidationResult.SIGNED_OUT, verifier.revalidate(credentials, "42", timeout).result());
        body = "{\"code\":0,\"data\":{\"isLogin\":false}}";
        assertEquals(SessionValidationResult.SIGNED_OUT, verifier.revalidate(credentials, "42", timeout).result());
    }

    @Test
    void anonymousAndQrRequestsStayIndependentOfAccountCookies() throws Exception {
        headers = List.of("SESSDATA=fixture; Domain=bilibili.com; Path=/; Secure",
                "sid=second; Domain=.bilibili.com; Path=/", "other=ignored");
        login.poll("fixture", credentials);
        headers = List.of();
        login.get(ACCOUNT, credentials);
        login.get(GENERATE, credentials);
        new BilibiliHttpClient().get(HttpRequest.newBuilder(local).build());
        assertEquals(4, cookies.size());
        assertNull(cookies.get(0));
        assertEquals("SESSDATA=fixture; sid=second", cookies.get(1));
        assertNull(cookies.get(2));
        assertNull(cookies.get(3));
        assertThrows(IllegalArgumentException.class, () -> http.get(credentials.request(ACCOUNT, null)));
    }

    @Test
    void pollKeyCannotChangeDestinationOrAddParameters() {
        var uri = credentials.request(POLL, "fixture&extra=1#test").uri();
        assertEquals("https", uri.getScheme());
        assertEquals("passport.bilibili.com", uri.getHost());
        assertNull(uri.getFragment());
        assertTrue(uri.getRawQuery().endsWith("qrcode_key=fixture%26extra%3D1%23test"));
        assertThrows(LoginException.class, () -> login.get(POLL, credentials));
    }

    @Test
    void strictNavigationRetainsFailureCodeButNoProviderText() {
        body = "{\"code\":-101,\"message\":\"private\"}";
        var error = assertThrows(BilibiliApiException.class, () -> login.get(ACCOUNT, credentials));
        assertEquals(-101, error.platformCode().orElseThrow());
        assertFalse(error.toString().contains("private"));
        assertNull(error.getCause());
    }

    @Test
    void refusesRedirectsAndRejectsTheirNewCookies() {
        status = 302;
        headers = List.of("SESSDATA=fake; Domain=bilibili.com; Path=/");
        var failure = assertThrows(BilibiliApiException.class, () -> login.poll("private", credentials));
        assertEquals(Reason.PROTOCOL, failure.reason());
        assertEquals(1, cookies.size());
        assertFalse(credentials.hasSession());
    }

    @Test
    void removalOnDeniedResponseTakesEffectWithoutInstallingReplacements() {
        credentials.receive(POLL, List.of("SESSDATA=fake; Domain=bilibili.com; Path=/"), true);
        status = 403;
        headers = List.of("SESSDATA=; Domain=bilibili.com; Path=/", "sid=fake; Path=/");
        assertThrows(BilibiliApiException.class, () -> login.get(ACCOUNT, credentials));
        assertFalse(credentials.hasSession());
        assertTrue(credentials.request(ACCOUNT, null).headers().firstValue("Cookie").isEmpty());
    }

    @Test
    void capturesIndependentOutcomesWithoutLeakingResponseDetails() throws Exception {
        login.get(GENERATE, credentials);
        var first = login.diagnostics();
        for (int code : new int[]{408, 503, 429, 403}) {
            status = code;
            assertThrows(BilibiliApiException.class, () -> login.get(DEVICE, credentials));
        }
        status = 200;
        body = "synthetic-private-body";
        var invalid = assertThrows(BilibiliApiException.class, () -> login.poll("private-key", credentials));
        assertNull(invalid.getCause());
        assertFalse(invalid.toString().contains("private"));
        assertEquals(1, first.requests());
        assertEquals(new LoginHttpDiagnostics(6, 1, 1, 1, 1, 1, 1, 0), login.diagnostics());
        assertFalse(login.diagnostics().toString().contains("private"));
    }

    @Test
    void closingDuringBlockedHttpCancelsWorkerWithoutWaitingForServer() throws Exception {
        stall = true;
        var task = new FutureTask<>(() -> login.poll("fixture", credentials));
        new Thread(task).start();
        assertTrue(received.await(3, SECONDS));
        credentials.close();
        var failure = assertThrows(ExecutionException.class, () -> task.get(3, SECONDS));
        assertInstanceOf(CancellationException.class, failure.getCause());
        assertEquals(1, login.diagnostics().cancelledRequests());
        assertEquals(0, login.diagnostics().successfulRequests());
    }

    @Test
    void staleWorkerCannotReturnSuccessOrInstallCookiesAfterClose() throws Exception {
        var delayed = new LoginHttpClient((request, timeout, sink) -> {
            received.countDown();
            try {
                release.await(4, SECONDS);
            } catch (InterruptedException ignored) {
                // Simulate a transport that still returns a response after cancellation.
            }
            assertThrows(CancellationException.class, () -> sink.accept(List.of("sid=private"), true));
            return com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        });
        var task = new FutureTask<>(() -> delayed.poll("fixture", credentials));
        new Thread(task).start();
        assertTrue(received.await(3, SECONDS));
        credentials.close();
        release.countDown();
        var failure = assertThrows(ExecutionException.class, () -> task.get(3, SECONDS));
        assertInstanceOf(CancellationException.class, failure.getCause());
        assertEquals(1, delayed.diagnostics().cancelledRequests());
    }
}
