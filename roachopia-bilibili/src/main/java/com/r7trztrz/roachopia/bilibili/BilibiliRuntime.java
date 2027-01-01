package com.r7trztrz.roachopia.bilibili;

import com.r7trztrz.roachopia.bilibili.auth.room.RoomAccessPolicy;
import com.r7trztrz.roachopia.bilibili.auth.session.BilibiliConnectionManager;
import com.r7trztrz.roachopia.bilibili.auth.session.LoginCoordinator;
import com.r7trztrz.roachopia.core.live.LiveConnectionManager;

import java.util.concurrent.ScheduledThreadPoolExecutor;

/**
 * Own one login session and one room client with a common serialized lifecycle.
 *
 * @author Simon Tian
 */
public final class BilibiliRuntime implements AutoCloseable {
    private final ScheduledThreadPoolExecutor dispatcher;
    private final LoginCoordinator login;
    private final BilibiliLiveClient client;
    private final LiveConnectionManager connections;
    private boolean closed;

    public BilibiliRuntime() {
        this(new ScheduledThreadPoolExecutor(1, task -> new Thread(task, "bilibili-dispatch")));
    }

    BilibiliRuntime(ScheduledThreadPoolExecutor dispatcher) {
        this.dispatcher = dispatcher;
        dispatcher.setRemoveOnCancelPolicy(true);
        dispatcher.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        login = new LoginCoordinator(dispatcher);
        var policy = Boolean.getBoolean("roachopia.dev") ? RoomAccessPolicy.DEVELOPMENT : RoomAccessPolicy.PRODUCTION;
        client = new BilibiliLiveClient(login.attachRooms(dispatcher, policy));
        connections = new BilibiliConnectionManager(client, login, policy);
    }

    public LoginCoordinator authenticator() { return login; }
    public LiveConnectionManager connections() { return connections; }
    public BilibiliLiveClient client() { return client; }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        // Queue teardown before stopping the dispatcher, including from listener callbacks.
        client.close();
        login.close();
        dispatcher.execute(dispatcher::shutdown);
    }
}
