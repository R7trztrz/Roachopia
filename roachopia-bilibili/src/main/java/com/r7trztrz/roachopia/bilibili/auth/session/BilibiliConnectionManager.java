package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.room.RoomAccessPolicy;
import com.r7trztrz.roachopia.bilibili.room.RoomReference;
import com.r7trztrz.roachopia.core.live.*;
import com.r7trztrz.roachopia.core.live.LiveConnectionRequest.Mode;
import com.r7trztrz.roachopia.core.live.auth.LoginListener;

import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import static com.r7trztrz.roachopia.core.live.LiveConnectionRequest.Mode.AUTHENTICATED;

/**
 * Serialize user actions without overlapping sockets. Login and ownership checks precede the cutover.
 *
 * @author Simon Tian
 */
public final class BilibiliConnectionManager implements LiveConnectionManager {
    private final LiveClient client;
    private final LoginCoordinator login;
    private final RoomAccessPolicy policy;
    private Mode active;
    private CompletableFuture<LiveConnectionRequest> pending;
    private boolean preparing;
    private boolean stopping;
    private CompletionStage<Void> stopped;

    public BilibiliConnectionManager(LiveClient client, LoginCoordinator login, RoomAccessPolicy policy) {
        this.client = Objects.requireNonNull(client);
        this.login = Objects.requireNonNull(login);
        this.policy = Objects.requireNonNull(policy);
    }

    @Override public synchronized CompletionStage<LiveConnectionRequest> connect(
            String input, Mode mode, LoginListener listener, LiveClientListener events) {
        Objects.requireNonNull(mode);
        Objects.requireNonNull(events);
        if (pending != null || stopping) return CompletableFuture.failedStage(new IllegalStateException("Busy"));
        String number;
        try {
            number = input.isBlank() && mode == AUTHENTICATED ? "" : RoomReference.normalize(input);
        } catch (IllegalArgumentException invalid) {
            return CompletableFuture.failedStage(invalid);
        }
        var operation = new CompletableFuture<LiveConnectionRequest>();
        pending = operation;
        preparing = mode == AUTHENTICATED;
        CompletionStage<String> target = preparing
                ? login.signInForRoom(listener).thenCompose(identity -> resolve(operation, number))
                : CompletableFuture.completedStage(number);
        target.thenCompose(id -> replace(operation, new LiveConnectionRequest(id, mode), events))
                .whenComplete((request, error) -> finish(operation, request, error));
        return operation.minimalCompletionStage();
    }

    private synchronized CompletionStage<String> resolve(CompletableFuture<?> operation, String number) {
        if (pending != operation) return CompletableFuture.failedStage(new CancellationException());
        var target = number.isEmpty() ? login.accountRoom().thenApply(room -> room.orElseThrow(
                () -> new IllegalArgumentException("Enter a room number"))) : CompletableFuture.completedStage(number);
        // Without a live guest connection the ordinary initialization already checks ownership.
        if (active != Mode.ANONYMOUS || client.state() == ConnectionState.DISCONNECTED || client.state() == ConnectionState.FAILED) return target;
        return target.thenCompose(id -> preflight(operation, id));
    }

    private synchronized CompletionStage<String> preflight(CompletableFuture<?> operation, String id) {
        if (pending != operation) return CompletableFuture.failedStage(new CancellationException());
        return login.verifyRoom(id).thenApply(result -> {
            var denied = policy.rejection(result.ownership());
            if (denied.isPresent()) throw new LiveConnectionException(denied.get());
            return Long.toString(result.roomId());
        });
    }

    private synchronized CompletionStage<LiveConnectionRequest> replace(CompletableFuture<?> operation,
            LiveConnectionRequest request, LiveClientListener listener) {
        if (pending != operation) return CompletableFuture.failedStage(new CancellationException());
        preparing = false;
        boolean signOut = active == AUTHENTICATED && request.mode() == Mode.ANONYMOUS;
        // The old dispatcher settles its pending orders before the next listener starts.
        var stopped = client.disconnect();
        if (signOut) stopped = stopped.thenCompose(ignored -> login.logout());
        return stopped.thenCompose(ignored -> open(operation, request, listener));
    }

    private synchronized CompletionStage<LiveConnectionRequest> open(CompletableFuture<?> operation,
            LiveConnectionRequest request, LiveClientListener listener) {
        if (pending != operation) return CompletableFuture.failedStage(new CancellationException());
        active = request.mode();
        return client.connect(request, listener).thenApply(ignored -> request);
    }

    private synchronized void finish(CompletableFuture<LiveConnectionRequest> operation,
                                     LiveConnectionRequest request, Throwable error) {
        if (pending != operation) return;
        pending = null;
        preparing = false;
        if (error == null) operation.complete(request);
        else operation.completeExceptionally(error);
    }

    @Override public synchronized CompletionStage<Void> disconnect() {
        if (stopping) return stopped;
        stopping = true;
        var result = new CompletableFuture<Void>();
        stopped = result.minimalCompletionStage();
        var old = pending;
        pending = null;
        if (old != null) old.cancel(false);
        if (preparing) {
            login.cancelRoomVerification();
            login.cancel();
        }
        preparing = false;
        boolean signOut = active == AUTHENTICATED;
        active = null;
        var done = client.disconnect();
        if (signOut) done = done.thenCompose(ignored -> login.logout());
        done.whenComplete((ignored, failure) -> {
            synchronized (this) { stopping = false; }
            if (failure == null) result.complete(null);
            else result.completeExceptionally(failure);
        });
        return result.minimalCompletionStage();
    }
}
