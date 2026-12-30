package com.r7trztrz.roachopia.bilibili.transport;

import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.room.ChannelEndpoint;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.*;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;
import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * One binary WebSocket per connection attempt. Invoke public operations on the
 * owner's serial dispatcher and close before shutting it down. Neither the
 * dispatcher nor the HTTP client is owned by this transport.
 *
 * @author Simon Tian
 */
public final class WebSocketTransport implements AutoCloseable {
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final int SEND_TIMEOUT_SECONDS = 5;

    private final HttpClient client;
    private final Executor dispatcher;
    private final TransportListener listener;
    private final BinaryMessageAssembler assembler = new BinaryMessageAssembler();
    private CompletableFuture<WebSocket> opening;
    private WebSocket socket;
    private boolean sending;
    private volatile boolean closed;
    private long receivedBytes;
    private long receivedMessages;
    private long currentBytes;
    private long peakBytes;

    public WebSocketTransport(HttpClient client, Executor dispatcher, TransportListener listener) {
        this.client = Objects.requireNonNull(client);
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.listener = Objects.requireNonNull(listener);
    }

    public void open(ChannelEndpoint endpoint) {
        open(endpoint.uri());
    }

    // Package-local seam for a loopback server. Production uses validated endpoints.
    void open(URI uri) {
        if (closed || opening != null || socket != null) {
            throw new IllegalStateException("Transport is single-use");
        }
        opening = client.newWebSocketBuilder().connectTimeout(CONNECT_TIMEOUT)
                .header("Origin", "https://live.bilibili.com")
                .buildAsync(uri, new Receiver());
        opening.copy().orTimeout(CONNECT_TIMEOUT.toSeconds(), SECONDS)
                .whenCompleteAsync(this::opened, dispatcher);
    }

    private void opened(WebSocket connected, Throwable failure) {
        if (closed) {
            if (connected != null) connected.abort();
            return;
        }
        if (failure != null) {
            fail(classify(failure));
            return;
        }
        opening = null;
        socket = connected;
        try {
            listener.onOpen();
            requestNext();
        } catch (RuntimeException invalid) {
            fail(PROTOCOL);
        }
    }

    /** Send one complete binary message. Await completion before sending again. */
    public CompletionStage<Void> send(byte[] bytes) {
        if (closed || socket == null || sending) {
            throw new IllegalStateException("Transport is not ready to send");
        }
        var data = ByteBuffer.wrap(bytes.clone());
        sending = true;
        return socket.sendBinary(data, true).orTimeout(SEND_TIMEOUT_SECONDS, SECONDS)
                .<Void>handleAsync((sent, failure) -> {
                    sending = false;
                    if (closed) throw new CancellationException();
                    if (failure != null) {
                        Reason reason = classify(failure);
                        fail(reason);
                        throw new LiveConnectionException(reason);
                    }
                    return null;
                }, dispatcher).minimalCompletionStage();
    }

    /** Largest observed wire message, including the first fragment crossing the limit. */
    public long peakMessageBytes() {
        return peakBytes;
    }

    public long receivedBytes() {
        return receivedBytes;
    }

    public long receivedMessages() {
        return receivedMessages;
    }

    private void receive(ByteBuffer data, boolean last) {
        if (closed) return;
        receivedBytes += data.remaining();
        currentBytes += data.remaining();
        peakBytes = Math.max(peakBytes, currentBytes);
        try {
            var message = assembler.append(data, last);
            if (message.isEmpty()) {
                requestNext();
                return;
            }
            receivedMessages++;
            currentBytes = 0;
            listener.onMessage(message.get()).whenCompleteAsync((ignored, failure) -> {
                if (failure == null) requestNext();
                else fail(classify(failure));
            }, dispatcher);
        } catch (IOException | RuntimeException invalid) {
            fail(PROTOCOL);
        }
    }

    private void requestNext() {
        if (!closed) socket.request(1);
    }

    private static Reason classify(Throwable failure) {
        while (failure instanceof CompletionException && failure.getCause() != null) {
            failure = failure.getCause();
        }
        if (failure instanceof LiveConnectionException known) return known.reason();
        if (failure instanceof TimeoutException || failure instanceof HttpTimeoutException) return TIMEOUT;
        if (failure instanceof java.net.ProtocolException) return PROTOCOL;
        if (failure instanceof WebSocketHandshakeException rejected) {
            return BilibiliApiException.classifyStatus(rejected.getResponse().statusCode());
        }
        return NETWORK;
    }

    private void fail(Reason reason) {
        if (closed) return;
        terminate();
        if (socket != null) socket.abort();
        listener.onFailure(reason);
    }

    private void terminate() {
        closed = true;
        assembler.close();
        if (opening != null) {
            // A successful handshake may already be queued on the dispatcher.
            opening.thenAccept(WebSocket::abort);
            opening.cancel(true);
            opening = null;
        }
    }

    @Override
    public void close() {
        if (closed) return;
        terminate();
        listener.onLocalClose();
        if (socket != null) {
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "").orTimeout(SEND_TIMEOUT_SECONDS, SECONDS)
                    .whenComplete((ignored, failure) -> socket.abort());
        }
    }

    /**
     * Bridge JDK callbacks to the dispatcher. Default ping/pong handlers replenish
     * their own demand. The JDK also replies to incoming ping and close frames.
     *
     * @author Simon Tian
     */
    private final class Receiver implements WebSocket.Listener {
        @Override
        public void onOpen(WebSocket ws) {
            // The handshake completion requests the first callback after publishing readiness.
        }

        // A peer may finish sending while local shutdown is stopping the dispatcher.
        private CompletionStage<?> dispatch(WebSocket ws, Runnable callback) {
            if (closed) return null;
            try {
                return CompletableFuture.runAsync(() -> {
                    if (!closed) callback.run();
                }, dispatcher);
            } catch (RejectedExecutionException stopped) {
                ws.abort();
                return null;
            }
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer data, boolean last) {
            // Keep the JDK buffer valid until the dispatcher has copied the fragment.
            return dispatch(ws, () -> receive(data, last));
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            return dispatch(ws, () -> fail(PROTOCOL));
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
            return dispatch(ws, () -> {
                terminate();
                listener.onClosed(statusCode);
            });
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            dispatch(ws, () -> fail(classify(error)));
        }
    }
}
