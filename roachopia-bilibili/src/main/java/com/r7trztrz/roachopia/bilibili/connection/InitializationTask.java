package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.live.LiveSession;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Future;

/**
 * One cancellable preparation. The result is read-only to callers. Cancelling
 * this handle also interrupts the underlying work, unlike cancelling a copy
 * of the completion stage.
 *
 * @author Simon Tian
 */
public final class InitializationTask {
    private final ConnectionInitializer owner;
    final LiveSession.Attempt attempt;
    final Deadline deadline;
    final CompletableFuture<ConnectionPlan> result = new CompletableFuture<>();
    Future<?> worker;
    Future<?> timer;

    InitializationTask(ConnectionInitializer owner, LiveSession.Attempt attempt, Deadline deadline) {
        this.owner = owner;
        this.attempt = attempt;
        this.deadline = deadline;
    }

    public CompletionStage<ConnectionPlan> result() {
        return result.minimalCompletionStage();
    }

    /** Returns true only if this call invalidated a pending attempt. */
    public boolean cancel() {
        return owner.cancel(this);
    }
}
