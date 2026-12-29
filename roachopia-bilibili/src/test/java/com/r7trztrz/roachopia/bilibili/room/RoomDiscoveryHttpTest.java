package com.r7trztrz.roachopia.bilibili.room;

import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises discovery over loopback with controlled HTTP and platform status codes.
 *
 * @author Simon Tian
 */
@Timeout(10)
class RoomDiscoveryHttpTest {
    private static final BilibiliHttpClient HTTP = new BilibiliHttpClient();
    private final AtomicInteger hits = new AtomicInteger();
    private HttpServer server;
    private RoomDiscovery discovery;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        discovery = new RoomDiscovery(HTTP, URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/room"));
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void respond(int status, String body) {
        server.createContext("/room", exchange -> {
            try (exchange) {
                hits.incrementAndGet();
                boolean valid = "GET".equals(exchange.getRequestMethod())
                        && "id=123".equals(exchange.getRequestURI().getRawQuery())
                        && exchange.getRequestHeaders().getFirst("Cookie") == null;
                byte[] payload = body.getBytes(UTF_8);
                exchange.sendResponseHeaders(valid ? status : 400, payload.length);
                exchange.getResponseBody().write(payload);
            }
        });
    }

    @Test
    void canResolveAnOfflineRoomWithoutLogin() throws Exception {
        respond(200, "{\"code\":0,\"data\":{\"room_id\":456,\"live_status\":0,\"uid\":789}}");
        assertEquals(new RoomInfo(123, 456, LiveRoomStatus.OFFLINE, OptionalLong.of(789)), discovery.resolve("123"));
        assertEquals(1, hits.get());
    }

    @Test
    void onlyExplicitPlatformCodeMeansRoomNotFound() {
        respond(200, "{\"code\":60004}");
        var failure = assertThrows(BilibiliApiException.class, () -> discovery.resolve("123"));
        assertEquals(Reason.ROOM_NOT_FOUND, failure.reason());
        assertEquals(60004, failure.platformCode().orElseThrow());
        assertEquals(200, failure.httpStatus().orElseThrow());
    }

    @Test
    void httpNotFoundIsAnEndpointError() {
        respond(404, "{\"code\":60004}");
        var failure = assertThrows(BilibiliApiException.class, () -> discovery.resolve("123"));
        assertEquals(Reason.PROTOCOL, failure.reason());
        assertEquals(404, failure.httpStatus().orElseThrow());
        assertTrue(failure.platformCode().isEmpty());
    }

    @Test
    void unrelatedRefusalIsPreservedWithoutRetry() {
        respond(200, "{\"code\":-352}");
        var failure = assertThrows(BilibiliApiException.class, () -> discovery.resolve("123"));
        assertEquals(Reason.ACCESS_DENIED, failure.reason());
        assertEquals(-352, failure.platformCode().orElseThrow());
        assertEquals(1, hits.get());
    }

    @Test
    void rejectsInvalidReferencesBeforeSendingAnything() {
        respond(200, "{}");
        assertThrows(IllegalArgumentException.class, () -> discovery.resolve("123&other=4"));
        assertEquals(0, hits.get());
    }
}
