package com.r7trztrz.roachopia.bilibili.connection;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Shared by all attempts of one client. Stop only after cancelling its current
 * initialization, retry and socket on the dispatcher.
 *
 * @author Simon Tian
 */
final class ConnectionExecutors implements AutoCloseable {
    final ScheduledThreadPoolExecutor dispatcher;
    private final boolean ownsDispatcher;
    final ThreadPoolExecutor network = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(1), work -> new Thread(work, "bilibili-network"));

    ConnectionExecutors() {
        this(null);
    }

    ConnectionExecutors(ScheduledThreadPoolExecutor shared) {
        ownsDispatcher = shared == null;
        dispatcher = ownsDispatcher ? new ScheduledThreadPoolExecutor(1,
                work -> new Thread(work, "bilibili-dispatch")) : shared;
        if (!ownsDispatcher) return;
        dispatcher.setRemoveOnCancelPolicy(true);
        dispatcher.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    }

    @Override
    public void close() {
        network.shutdownNow();
        if (ownsDispatcher) dispatcher.shutdown();
    }
}
