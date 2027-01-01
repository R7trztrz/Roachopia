package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.room.*;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.bilibili.room.RoomInfo;
import com.r7trztrz.roachopia.bilibili.room.RoomReference;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.time.Duration;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

/**
 * One replaceable room check on the login dispatcher. Only the numeric room ID
 * and remaining timeout cross into the public network lookup.
 *
 * @author Simon Tian
 */
final class RoomVerification {
    /**
     * Public lookup without credentials or configurable target URLs.
     *
     * @author Simon Tian
     */
    @FunctionalInterface
    interface Lookup {
        RoomInfo resolve(String room, Duration budget) throws InterruptedException, BilibiliApiException;
    }

    /**
     * Identity validation and room lookup have independent deadlines.
     *
     * @author Simon Tian
     */
    private static final class Task {
        final long started = System.nanoTime();
        final CompletableFuture<RoomOwnershipResult> result = new CompletableFuture<>();
        Future<?> network;
        ScheduledFuture<?> timer;
    }

    private final ScheduledExecutorService serial;
    private final ThreadPoolExecutor network;
    private final Lookup lookup;
    private final BooleanSupplier closed;
    private Task active;
    private long attempts, owned, others, unknown, failures, cancellations, late;
    private Duration duration = Duration.ZERO;

    RoomVerification(ScheduledExecutorService serial, ThreadPoolExecutor network, Lookup lookup,
                     BooleanSupplier closed) {
        this.serial = serial;
        this.network = network;
        this.lookup = lookup;
        this.closed = closed;
    }

    RoomVerificationDiagnostics snapshot() {
        return new RoomVerificationDiagnostics(attempts, owned, others, unknown, failures, cancellations, late, duration);
    }

    CompletionStage<RoomOwnershipResult> start(LoginSession owner, String input) {
        cancel();
        String room = RoomReference.normalize(input);
        var task = new Task();
        active = task;
        attempts++;
        owner.verifiedIdentity().whenComplete((identity, failure) -> {
            if (!current(task)) return;
            if (failure != null) {
                fail(task, Reason.LOGIN_UNVERIFIED);
                return;
            }
            long limit = BilibiliHttpClient.REQUEST_TIMEOUT.toNanos();
            long deadline = System.nanoTime() + limit;
            task.timer = serial.schedule(() -> {
                if (active == task) fail(task, Reason.TIMEOUT);
            }, limit, TimeUnit.NANOSECONDS);
            try {
                task.network = network.submit(() -> resolve(task, room, deadline, (info, error) -> {
                    if (!current(task)) return;
                    task.network = null;
                    if (deadline - System.nanoTime() <= 0) fail(task, Reason.TIMEOUT);
                    else if (error != null) fail(task, error);
                    else finish(task, owner, identity, info);
                }));
            } catch (RejectedExecutionException busy) {
                fail(task, Reason.NETWORK);
            }
        });
        return task.result.minimalCompletionStage();
    }

    private void resolve(Task task, String room, long deadline, BiConsumer<RoomInfo, Reason> done) {
        try {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) return; // The dispatcher owns timeout completion.
            var info = lookup.resolve(room, Duration.ofNanos(remaining));
            post(() -> done.accept(info, null));
        } catch (BilibiliApiException error) {
            post(() -> done.accept(null, error.reason()));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            post(() -> { if (active == task) fail(task, Reason.NETWORK); });
        } catch (RuntimeException unexpected) {
            post(() -> done.accept(null, Reason.PROTOCOL));
        }
    }

    private void post(Runnable result) {
        try {
            serial.execute(result);
        } catch (RejectedExecutionException stopped) {
            // Shutdown already cancelled the task.
        }
    }

    private void finish(Task task, LoginSession owner, SessionIdentitySnapshot identity, RoomInfo room) {
        task.timer.cancel(false);
        if (room == null) {
            fail(task, Reason.PROTOCOL);
            return;
        }
        // A scheduled validation may have started while the room was being resolved.
        owner.verifiedIdentity().whenComplete((latest, error) -> {
            if (!current(task)) return;
            if (error != null) {
                fail(task, Reason.LOGIN_UNVERIFIED);
                return;
            }
            if (!identity.equals(latest)) {
                cancel();
                return;
            }
            var result = RoomOwnershipVerifier.verify(identity, room);
            switch (result.ownership()) {
                case OWNED -> owned++;
                case OTHER_OWNER -> others++;
                case UNKNOWN -> unknown++;
            }
            release(task);
            task.result.complete(result);
        });
    }

    private boolean current(Task task) {
        if (task == active && !closed.getAsBoolean()) return true;
        late++;
        return false;
    }

    private void release(Task task) {
        active = null;
        duration = Duration.ofNanos(System.nanoTime() - task.started);
        if (task.timer != null) task.timer.cancel(false);
        if (task.network != null) {
            task.network.cancel(true);
            network.purge();
        }
    }

    private void fail(Task task, Reason reason) {
        failures++;
        release(task);
        task.result.completeExceptionally(new LiveConnectionException(reason));
    }

    void expire() {
        if (active != null) fail(active, Reason.LOGIN_EXPIRED);
    }

    void cancel() {
        if (active == null) return;
        var task = active;
        cancellations++;
        release(task);
        task.result.cancel(false);
    }
}
