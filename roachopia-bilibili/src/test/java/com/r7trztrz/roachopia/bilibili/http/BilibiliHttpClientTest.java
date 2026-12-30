package com.r7trztrz.roachopia.bilibili.http;

import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;

import static com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient.MAX_RESPONSE_BYTES;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises JDK HTTP behavior on loopback only, including cancellation and slow bodies.
 *
 * @author Simon Tian
 */
@Timeout(10)
class BilibiliHttpClientTest {
    @Test
    void acceptsLoggedOutStatusOnlyForGuestNavigation() throws Exception {
        var guest = BilibiliHttpClient.GUEST_NAVIGATION;
        byte[] loggedOut = "{\"code\":-101}".getBytes(UTF_8);
        assertEquals(-101, BilibiliHttpClient.parse(loggedOut, guest).path("code").intValue());
        assertThrows(BilibiliApiException.class, () -> BilibiliHttpClient.parse(loggedOut, guest.resolve("/room")));
        assertThrows(BilibiliApiException.class,
                () -> BilibiliHttpClient.parse("{\"code\":-403}".getBytes(UTF_8), guest));
    }

    private static final BilibiliHttpClient CLIENT = new BilibiliHttpClient();
    private final CountDownLatch release = new CountDownLatch(1);
    private final CountDownLatch started = new CountDownLatch(1);
    private HttpServer server;
    private URI uri;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api?test=private-data");
        server.start();
    }

    @AfterEach
    void stop() {
        release.countDown();
        if (server != null) server.stop(0);
    }

    private HttpRequest request() {
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(4)).build();
    }

    private void serveBody(int size, boolean chunked) {
        server.createContext("/api", exchange -> {
            try (exchange) {
                byte[] bytes = new byte[size];
                Arrays.fill(bytes, (byte) ' ');
                byte[] json = "{\"code\":0}".getBytes(UTF_8);
                System.arraycopy(json, 0, bytes, 0, json.length);
                exchange.sendResponseHeaders(200, chunked ? 0 : size);
                exchange.getResponseBody().write(bytes);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void acceptsExactLimit(boolean chunked) throws Exception {
        serveBody(MAX_RESPONSE_BYTES, chunked);
        assertEquals(0, CLIENT.get(request()).path("code").intValue());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void stopsOneByteOverLimit(boolean chunked) {
        serveBody(MAX_RESPONSE_BYTES + 1, chunked);
        var error = assertThrows(BilibiliApiException.class, () -> CLIENT.get(request()));
        assertEquals(Reason.PROTOCOL, error.reason());
        assertEquals(200, error.httpStatus().orElseThrow());
    }

    @ParameterizedTest
    @CsvSource({"401,ACCESS_DENIED", "403,ACCESS_DENIED", "404,PROTOCOL", "408,TIMEOUT",
            "429,RATE_LIMITED", "500,NETWORK", "503,NETWORK", "504,TIMEOUT"})
    void classifiesHttpStatusBeforeParsing(int status, Reason expected) {
        server.createContext("/api", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(status, -1);
            }
        });
        var error = assertThrows(BilibiliApiException.class, () -> CLIENT.get(request()));
        assertEquals(expected, error.reason());
        assertEquals(status, error.httpStatus().orElseThrow());
        assertTrue(error.platformCode().isEmpty());
        assertFalse(error.toString().contains("private-data"));
    }

    @Test
    void neverFollowsRedirects() {
        var hits = new AtomicInteger();
        server.createContext("/api", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Location", "/other");
                exchange.sendResponseHeaders(302, -1);
            }
        });
        server.createContext("/other", exchange -> {
            hits.incrementAndGet();
            exchange.close();
        });
        var error = assertThrows(BilibiliApiException.class, () -> CLIENT.get(request()));
        assertEquals(302, error.httpStatus().orElseThrow());
        assertEquals(0, hits.get());
    }

    private void stall(HttpExchange exchange) throws IOException {
        try (exchange) {
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write('{');
            exchange.getResponseBody().flush();
            started.countDown();
            try {
                release.await(7, SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Test
    void deadlineIncludesBodyTransfer() {
        server.createContext("/api", this::stall);
        var shortRequest = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(1)).build();
        var error = assertThrows(BilibiliApiException.class, () -> CLIENT.get(shortRequest));
        assertEquals(0, started.getCount());
        assertEquals(Reason.TIMEOUT, error.reason());
    }

    @Test
    void interruptCancelsBlockedRequestWithoutReportingNetworkFailure() throws Exception {
        server.createContext("/api", this::stall);
        var task = new FutureTask<>(() -> CLIENT.get(request()));
        var worker = new Thread(task, "http-cancellation-test");
        worker.setDaemon(true);
        worker.start();
        assertTrue(started.await(3, SECONDS));
        worker.interrupt();
        var failure = assertThrows(ExecutionException.class, () -> task.get(2, SECONDS));
        assertInstanceOf(InterruptedException.class, failure.getCause());
    }

    @Test
    void networkFailureDoesNotExposeTheRequestUri() {
        server.stop(0);
        server = null;
        var error = assertThrows(BilibiliApiException.class, () -> CLIENT.get(request()));
        assertEquals(Reason.NETWORK, error.reason());
        assertTrue(error.httpStatus().isEmpty());
        assertNull(error.getCause());
        assertFalse(error.toString().contains("private-data"));
    }

    @Test
    void rejectsMethodsOtherThanGet() {
        var post = HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.noBody()).build();
        assertThrows(IllegalArgumentException.class, () -> CLIENT.get(post));
    }
}
