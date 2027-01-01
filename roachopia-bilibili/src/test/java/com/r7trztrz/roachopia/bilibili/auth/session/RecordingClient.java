package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Records room boundaries while the actual login coordinator processes synthetic QR responses.
 *
 * @author Simon Tian
 */
final class RecordingClient implements LiveClient, LiveClientListener {
    final List<String> calls = new CopyOnWriteArrayList<>();
    private volatile ConnectionState state = ConnectionState.DISCONNECTED;
    boolean refuse;

    @Override public LivePlatform platform() { return LivePlatform.BILIBILI; }
    @Override public ConnectionState state() { return state; }
    @Override public CompletionStage<LiveDiagnostics> diagnostics() { throw new UnsupportedOperationException(); }
    @Override public CompletionStage<Boolean> retryNow() { return CompletableFuture.completedStage(false); }
    @Override public CompletionStage<Void> connect(LiveConnectionRequest request, LiveClientListener listener) {
        if (state == ConnectionState.CONNECTED) throw new AssertionError("Overlapping connection");
        calls.add(request.mode() + "/" + request.roomId());
        state = refuse ? ConnectionState.FAILED : ConnectionState.CONNECTED;
        return refuse ? CompletableFuture.failedStage(new LiveConnectionException(LiveConnectionException.Reason.NETWORK))
                : CompletableFuture.completedStage(null);
    }

    @Override public CompletionStage<Void> disconnect() {
        if (state != ConnectionState.DISCONNECTED) calls.add("stop");
        state = ConnectionState.DISCONNECTED;
        return CompletableFuture.completedStage(null);
    }

    @Override public void close() { disconnect(); }
    @Override public void onStateChanged(UUID id, ConnectionState state) {}
    @Override public void onRoomStatus(UUID id, String room, LiveRoomStatus status) {}
    @Override public void onEvent(UUID id, LiveEvent event) {}
    @Override public void onFailure(UUID id, LiveConnectionException.Reason reason) {}
}
