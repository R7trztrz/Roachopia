package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.qr.QrPollingPolicy;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.core.live.auth.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static com.r7trztrz.roachopia.bilibili.auth.session.QrChallengeDecoderTest.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Real HTTP transport, synthetic authorization. Prove the account request alone receives
 * session cookies and that a second login starts clean after local logout.
 *
 * @author Simon Tian
 */
class LoginLoopbackTest implements LoginListener, LoginCoordinator.Profiles {
    private final List<LoginState> states = new CopyOnWriteArrayList<>();

    @Override public void onStateChanged(UUID id, LoginSnapshot snapshot) { states.add(snapshot.state()); }
    @Override public void onQrCode(UUID id, LoginQrCode code) {}
    @Override public Optional<String> room(long uid) { return Optional.empty(); }
    @Override public Optional<byte[]> avatar(URI url) { return Optional.empty(); }

    @Test
    @Timeout(15)
    void sessionCookiesAreScopedToOneSuccessfulLogin() throws Exception {
        var peer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var polls = new AtomicInteger();
        var hasCookie = new CopyOnWriteArrayList<Boolean>();
        peer.createContext("/", request -> {
            try (request) {
                hasCookie.add(request.getRequestHeaders().containsKey("Cookie"));
                String json = switch (request.getRequestURI().getPath()) {
                    case "/generate" -> response(URL, KEY).toString();
                    case "/poll" -> {
                        if (polls.getAndIncrement() % 2 == 0) yield "{\"code\":0,\"data\":{\"code\":86090}}";
                        var headers = request.getResponseHeaders();
                        headers.add("Set-Cookie", "SESSDATA=synthetic; Domain=bilibili.com; Path=/; Secure");
                        headers.add("Set-Cookie", "DedeUserID=42; Domain=bilibili.com; Path=/; Secure");
                        yield "{\"code\":0,\"data\":{\"code\":0}}";
                    }
                    case "/nav" -> "{\"code\":0,\"data\":{\"isLogin\":true,\"mid\":42,\"uname\":\"fixture\"}}";
                    default -> "{}";
                };
                byte[] body = json.getBytes(UTF_8);
                request.sendResponseHeaders(200, body.length);
                request.getResponseBody().write(body);
            }
        });
        peer.start();
        var http = new BilibiliHttpClient();
        var login = new LoginHttpClient((request, timeout, sink) -> {
            String path = request.uri().getPath();
            var local = URI.create("http://127.0.0.1:" + peer.getAddress().getPort() + path.substring(path.lastIndexOf('/')));
            return http.loginGet(HttpRequest.newBuilder(request, (name, value) -> true).uri(local).build(), timeout, sink);
        });
        var policy = new QrPollingPolicy(Duration.ofMillis(10), Duration.ofSeconds(5));
        try (var coordinator = new LoginCoordinator(login, policy, System::nanoTime, this, null)) {
            for (int i = 0; i < 2; i++) {
                var account = coordinator.login(this).toCompletableFuture().get(5, SECONDS);
                assertEquals("fixture", account.nickname().orElseThrow());
                assertEquals(LoginState.LOGGED_IN, coordinator.snapshot().state());
                coordinator.logout().toCompletableFuture().get(2, SECONDS);
                assertTrue(coordinator.snapshot().identity().isEmpty());
            }
            assertEquals(List.of(false, false, false, true, false, false, false, true), hasCookie);
            assertEquals(2, Collections.frequency(states, LoginState.LOGGED_IN));
            assertEquals(2, Collections.frequency(states, LoginState.LOGGED_OUT));
        } finally {
            peer.stop(0);
        }
    }
}
