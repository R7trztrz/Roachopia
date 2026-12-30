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
final class LoopbackSocketServer extends WebSocketServer {
    final CompletableFuture<URI> ready = new CompletableFuture<>();
    final CompletableFuture<WebSocket> peer = new CompletableFuture<>();
    final CompletableFuture<byte[]> received = new CompletableFuture<>();
    final CompletableFuture<Integer> disconnected = new CompletableFuture<>();

    LoopbackSocketServer() {
        super(new InetSocketAddress("127.0.0.1", 0), 1);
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
        received.complete(bytes);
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
