package com.r7trztrz.roachopia.bilibili.transport;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;

/**
 * Single-peer fixture bound only to IPv4 loopback on an ephemeral port.
 *
 * @author Simon Tian
 */
public final class LoopbackSocketServer extends WebSocketServer {
    public final CompletableFuture<URI> ready = new CompletableFuture<>();
    public final CompletableFuture<WebSocket> peer = new CompletableFuture<>();
    public final CompletableFuture<byte[]> received = new CompletableFuture<>();
    public final CompletableFuture<byte[]> secondReceived = new CompletableFuture<>();
    public final CompletableFuture<Integer> disconnected = new CompletableFuture<>();

    public LoopbackSocketServer() {
        super(new InetSocketAddress("127.0.0.1", 0), 1);
    }

    public void connect(WebSocketTransport transport) {
        transport.open(ready.join());
    }

    @Override
    public void onStart() {
        ready.complete(URI.create("ws://127.0.0.1:" + getPort() + "/sub"));
    }

    @Override
    public void onOpen(WebSocket ws, ClientHandshake handshake) {
        peer.complete(ws);
    }

    @Override
    public void onMessage(WebSocket ws, ByteBuffer data) {
        byte[] bytes = new byte[data.remaining()];
        data.get(bytes);
        if (!received.complete(bytes)) secondReceived.complete(bytes);
    }

    @Override
    public void onMessage(WebSocket ws, String text) {
        received.completeExceptionally(new AssertionError("Expected binary data"));
    }

    @Override
    public void onClose(WebSocket ws, int code, String reason, boolean remote) {
        disconnected.complete(code);
    }

    @Override
    public void onError(WebSocket ws, Exception error) {
        ready.completeExceptionally(error);
        peer.completeExceptionally(error);
        received.completeExceptionally(error);
    }
}
