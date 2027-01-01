package com.r7trztrz.roachopia.bilibili;

import com.r7trztrz.roachopia.bilibili.connection.ConnectionCoordinator;
import com.r7trztrz.roachopia.bilibili.connection.LoginConnectionDiagnostics;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;

import java.util.concurrent.CompletionStage;

/**
 * Application entry point for one Bilibili room. Commands and snapshots are
 * asynchronous. Close permanently on shutdown, or disconnect to change rooms.
 * Authenticated requests require a supported login session and never downgrade.
 *
 * @author Simon Tian
 */
public final class BilibiliLiveClient implements LiveClient {
    private final ConnectionCoordinator coordinator;

    public BilibiliLiveClient() {
        this(ConnectionCoordinator.anonymous());
    }

    BilibiliLiveClient(ConnectionCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    @Override
    public LivePlatform platform() {
        return LivePlatform.BILIBILI;
    }

    @Override
    public ConnectionState state() {
        return coordinator.state();
    }

    public CompletionStage<LoginConnectionDiagnostics> loginDiagnostics() {
        return coordinator.loginDiagnostics();
    }

    @Override
    public CompletionStage<LiveDiagnostics> diagnostics() {
        return coordinator.diagnostics();
    }

    @Override
    public CompletionStage<Void> connect(LiveConnectionRequest request, LiveClientListener listener) {
        return coordinator.connect(request, listener);
    }

    @Override
    public CompletionStage<Void> disconnect() {
        return coordinator.disconnect();
    }

    @Override
    public CompletionStage<Boolean> retryNow() {
        return coordinator.retryNow();
    }

    @Override
    public void close() {
        coordinator.close();
    }
}
