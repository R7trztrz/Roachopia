package com.r7trztrz.roachopia.bilibili.auth.session;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * One on-demand worker for login I/O. A standalone preview owns its dispatch thread;
 * the integrated client can lend its dispatcher without transferring ownership.
 *
 * @author Simon Tian
 */
final class LoginExecutors implements AutoCloseable {
    // The standalone preview can queue one room lookup alongside one profile or login operation.
    final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(2), r -> new Thread(r, "bilibili-login"));
    final ScheduledExecutorService serial;
    private final boolean ownsSerial;

    LoginExecutors(ScheduledExecutorService shared) {
        ownsSerial = shared == null;
        if (ownsSerial) {
            var dispatcher = new ScheduledThreadPoolExecutor(1, r -> new Thread(r, "bilibili-auth-dispatch"));
            dispatcher.setRemoveOnCancelPolicy(true);
            dispatcher.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
            serial = dispatcher;
        } else serial = shared;
    }

    @Override public void close() {
        worker.shutdown();
        if (ownsSerial) serial.shutdown();
    }
}
