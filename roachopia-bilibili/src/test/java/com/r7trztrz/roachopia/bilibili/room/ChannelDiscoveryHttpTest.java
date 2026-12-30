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
import java.net.http.HttpRequest;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks per-attempt discovery using a local HTTP server and synthetic credentials.
 *
 * @author Simon Tian
 */
@Timeout(10)
class ChannelDiscoveryHttpTest {
    private static final RoomInfo ROOM = new RoomInfo(7, 42, LiveRoomStatus.OFFLINE, OptionalLong.empty());
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicInteger requests = new AtomicInteger();
    private HttpServer server;
    private ChannelDiscovery discovery;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        discovery = new ChannelDiscovery(new BilibiliHttpClient(), (id, remaining) -> {
            requests.incrementAndGet();
            assertEquals(42, id);
            var uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/channel?id=" + id);
            return HttpRequest.newBuilder(uri).GET().build();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void responses(String... bodies) {
        server.createContext("/channel", exchange -> {
            try (exchange) {
                int index = calls.getAndIncrement();
                byte[] bytes = bodies[Math.min(index, bodies.length - 1)].getBytes(UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
    }

    private String response(int index) {
        return """
                {"code":0,"data":{"token":"fixture-%1$d",
                "host_list":[{"host":"node%1$d.bilibili.com","wss_port":443}]}}
                """.formatted(index);
    }

    @Test
    void eachAttemptPairsFreshCredentialsWithItsOwnHostList() throws Exception {
        responses(response(1), response(2));
        var first = discovery.resolve(ROOM);
        var second = discovery.resolve(ROOM);
        assertEquals(42, second.roomId());
        assertEquals("fixture-1", first.token());
        assertEquals("node1.bilibili.com", first.endpointForAttempt(0).host());
        assertEquals("fixture-2", second.token());
        assertEquals("node2.bilibili.com", second.endpointForAttempt(1).host());
        assertEquals(2, requests.get());
        assertEquals(2, calls.get());
    }

    @Test
    void refusalDoesNotReuseAPreviousChannelOrRetry() throws Exception {
        responses(response(1), "{\"code\":-352}");
        discovery.resolve(ROOM);
        var error = assertThrows(BilibiliApiException.class, () -> discovery.resolve(ROOM));
        assertEquals(Reason.ACCESS_DENIED, error.reason());
        assertEquals(-352, error.platformCode().orElseThrow());
        assertEquals(2, calls.get());
    }

    @Test
    void missingChannelDataIsAProtocolError() {
        responses("{\"code\":0}");
        var error = assertThrows(BilibiliApiException.class, () -> discovery.resolve(ROOM));
        assertEquals(Reason.PROTOCOL, error.reason());
    }

    @Test
    void cancelledPreparationSendsNoRequest() {
        responses(response(1));
        var cancelled = new ChannelDiscovery(new BilibiliHttpClient(), (id, remaining) -> {
            throw new InterruptedException();
        });
        assertThrows(InterruptedException.class, () -> cancelled.resolve(ROOM));
        assertEquals(0, calls.get());
    }
}
