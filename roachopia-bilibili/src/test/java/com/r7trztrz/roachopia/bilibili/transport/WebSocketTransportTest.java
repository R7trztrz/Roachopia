package com.r7trztrz.roachopia.bilibili.transport;

import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import com.sun.net.httpserver.HttpServer;
import org.java_websocket.WebSocket;
import org.java_websocket.enums.Opcode;
import org.java_websocket.framing.PongFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.ByteBuffer;
import java.util.concurrent.*;

import static com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder.MAX_MESSAGE_BYTES;
import static java.util.concurrent.TimeUnit.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises actual JDK framing, flow control and lifecycle on a local socket.
 *
 * @author Simon Tian
 */
@Timeout(15)
class WebSocketTransportTest implements TransportListener {
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private final LoopbackSocketServer server = new LoopbackSocketServer();
    private final ExecutorService dispatcher = Executors.newSingleThreadExecutor();
    private final WebSocketTransport transport = new WebSocketTransport(CLIENT, dispatcher, this);
    private final CompletableFuture<Void> opened = new CompletableFuture<>();
    private final BlockingQueue<byte[]> messages = new LinkedBlockingQueue<>();
    private final BlockingQueue<Object> terminal = new LinkedBlockingQueue<>();
    private final CompletableFuture<Void> consumed = new CompletableFuture<>();
    private URI uri;

    @BeforeEach
    void startServer() throws Exception {
        server.start();
        uri = server.ready.get(5, SECONDS);
    }

    @AfterEach
    void stopServer() throws Exception {
        try {
            dispatcher.submit(transport::close).get(5, SECONDS);
            server.stop(1000);
        } finally {
            dispatcher.shutdownNow();
        }
    }

    private WebSocket connect() throws Exception {
        dispatcher.submit(() -> transport.open(uri)).get(5, SECONDS);
        opened.get(5, SECONDS);
        return server.peer.get(5, SECONDS);
    }

    @Override
    public void onOpen() {
        opened.complete(null);
    }

    @Override
    public CompletionStage<Void> onMessage(byte[] message) {
        messages.add(message);
        return consumed;
    }

    @Override
    public void onClosed(int statusCode) {
        terminal.add(statusCode);
    }

    @Override
    public void onFailure(Reason reason) {
        terminal.add(reason);
    }

    @Test
    void sendsIndependentBytesAndReassemblesAcrossControlFrames() throws Exception {
        var peer = connect();
        var sent = dispatcher.submit(() -> {
            byte[] payload = {1, 2};
            var result = transport.send(payload);
            payload[0] = 9;
            return result;
        }).get(5, SECONDS);
        sent.toCompletableFuture().get(5, SECONDS);
        assertArrayEquals(new byte[]{1, 2}, server.received.get(5, SECONDS));
        peer.sendFragmentedFrame(Opcode.BINARY, ByteBuffer.wrap(new byte[]{3}), false);
        peer.sendPing();
        peer.sendFrame(new PongFrame());
        peer.sendFragmentedFrame(Opcode.BINARY, ByteBuffer.wrap(new byte[]{4}), true);
        assertArrayEquals(new byte[]{3, 4}, messages.poll(5, SECONDS));
    }

    @Test
    void withholdsNextMessageUntilAsyncConsumptionFinishes() throws Exception {
        var peer = connect();
        peer.send(new byte[]{1});
        peer.send(new byte[]{2});
        assertArrayEquals(new byte[]{1}, messages.poll(5, SECONDS));
        assertNull(messages.poll(200, MILLISECONDS));
        consumed.complete(null);
        assertArrayEquals(new byte[]{2}, messages.poll(5, SECONDS));
    }

    @Test
    void acceptsExactLimitThenTerminatesOnFirstExcessByte() throws Exception {
        var peer = connect();
        consumed.complete(null);
        var limit = new byte[MAX_MESSAGE_BYTES];
        peer.send(limit);
        assertArrayEquals(limit, messages.poll(5, SECONDS));
        peer.sendFragmentedFrame(Opcode.BINARY, ByteBuffer.wrap(limit), false);
        peer.sendFragmentedFrame(Opcode.BINARY, ByteBuffer.wrap(new byte[]{1}), true);
        assertEquals(Reason.PROTOCOL, terminal.poll(5, SECONDS));
        assertEquals(MAX_MESSAGE_BYTES + 1L, dispatcher.submit(transport::peakMessageBytes).get(5, SECONDS));
        assertTrue(messages.isEmpty());
        server.disconnected.get(5, SECONDS);
    }

    @Test
    void remoteCloseReportsOnlyStatus() throws Exception {
        connect().close(1000, "private reason");
        assertEquals(1000, terminal.poll(5, SECONDS));
        dispatcher.submit(transport::close).get(5, SECONDS);
        assertTrue(terminal.isEmpty());
    }

    @Test
    void localCloseSuppressesLateDemandAndIsIdempotent() throws Exception {
        var peer = connect();
        peer.send(new byte[]{1});
        peer.send(new byte[]{2});
        assertNotNull(messages.poll(5, SECONDS));
        dispatcher.submit(() -> {
            transport.close();
            transport.close();
            assertThrows(IllegalStateException.class, () -> transport.open(uri));
            assertThrows(IllegalStateException.class, () -> transport.send(new byte[1]));
        }).get(5, SECONDS);
        consumed.complete(null);
        server.disconnected.get(5, SECONDS);
        assertNull(messages.poll(150, MILLISECONDS));
        assertTrue(terminal.isEmpty());
    }

    @Test
    void openingCanBeCancelledWithoutPublishingReadiness() throws Exception {
        dispatcher.submit(() -> {
            transport.open(uri);
            transport.close();
        }).get(5, SECONDS);
        assertNull(terminal.poll(150, MILLISECONDS));
        assertFalse(opened.isDone());
    }

    @ParameterizedTest
    @CsvSource({"401,ACCESS_DENIED", "403,ACCESS_DENIED", "404,PROTOCOL", "408,TIMEOUT",
            "429,RATE_LIMITED", "503,NETWORK", "504,TIMEOUT"})
    void classifiesHandshakeFailureLikeRoomDiscovery(int status, Reason reason) throws Exception {
        var refusal = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        refusal.createContext("/sub", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(status, -1);
            }
        });
        refusal.start();
        try {
            var endpoint = URI.create("ws://127.0.0.1:" + refusal.getAddress().getPort() + "/sub");
            dispatcher.submit(() -> transport.open(endpoint)).get(5, SECONDS);
            assertEquals(reason, terminal.poll(5, SECONDS));
            assertFalse(opened.isDone());
        } finally {
            refusal.stop(0);
        }
    }

    @Test
    void textCannotEnterBinaryDecoder() throws Exception {
        connect().send("unexpected");
        assertEquals(Reason.PROTOCOL, terminal.poll(5, SECONDS));
        assertTrue(messages.isEmpty());
    }

    @Test
    void failedConsumptionStopsDemandAndPreservesReason() throws Exception {
        var peer = connect();
        peer.send(new byte[]{1});
        peer.send(new byte[]{2});
        assertNotNull(messages.poll(5, SECONDS));
        consumed.completeExceptionally(new LiveConnectionException(Reason.ACCESS_DENIED));
        assertEquals(Reason.ACCESS_DENIED, terminal.poll(5, SECONDS));
        assertTrue(messages.isEmpty());
    }
}
