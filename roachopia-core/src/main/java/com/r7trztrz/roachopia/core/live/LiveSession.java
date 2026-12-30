package com.r7trztrz.roachopia.core.live;

import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Adapter-side lifecycle for a single explicit connection. The adapter owns
 * transport cleanup and calls all mutations on its serial dispatcher. Bind each
 * transport's callbacks to its own Attempt so delayed replies cannot affect a retry.
 *
 * @author Simon Tian
 */
public final class LiveSession {
    private final UUID id = UUID.randomUUID();
    private final LivePlatform platform;
    private final LiveClientListener listener;
    private final CompletableFuture<Void> joined = new CompletableFuture<>();
    private volatile ConnectionState state = ConnectionState.DISCONNECTED;
    private Attempt current;
    private ConnectionPhase phase;
    private String roomId;
    private LiveRoomStatus status;

    public LiveSession(LivePlatform platform, LiveClientListener listener) {
        this.platform = Objects.requireNonNull(platform, "platform");
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public ConnectionState state() {
        return state;
    }

    public UUID id() {
        return id;
    }

    /** Read progress and the last confirmed room on the session dispatcher. */
    public Optional<ConnectionPhase> phase() {
        return Optional.ofNullable(phase);
    }

    public Optional<String> roomId() {
        return Optional.ofNullable(roomId);
    }

    public Optional<LiveRoomStatus> roomStatus() {
        return Optional.ofNullable(status);
    }

    public CompletionStage<Void> firstJoin() {
        return joined.minimalCompletionStage();
    }

    public Attempt start() {
        if (current != null || joined.isDone()) {
            throw new IllegalStateException("Create a new session for each connection");
        }
        current = new Attempt();
        transition(ConnectionState.CONNECTING);
        return current;
    }

    /** Invalidate pending callbacks before asking the transport to stop. */
    public void beginDisconnect() {
        if (state == ConnectionState.DISCONNECTED || state == ConnectionState.DISCONNECTING) {
            return;
        }
        current = null;
        transition(ConnectionState.DISCONNECTING);
        joined.cancel(false);
    }

    public void disconnected() {
        if (state == ConnectionState.DISCONNECTING) {
            transition(ConnectionState.DISCONNECTED);
        }
    }

    private void transition(ConnectionState next) {
        if (state != next) {
            phase = null;
            state = next;
            listener.onStateChanged(id, next);
        }
    }

    /**
     * Handle for exactly one transport attempt within a logical session.
     *
     * @author Simon Tian
     */
    public final class Attempt {
        private Attempt() {
        }

        /** Check on the serial dispatcher before accepting a prepared transport. */
        public boolean isConnecting() {
            return current == this && (state == ConnectionState.CONNECTING || state == ConnectionState.RECONNECTING);
        }

        /** A replacement attempt must never inherit its predecessor's acknowledgement. */
        public boolean isJoined() {
            return current == this && state == ConnectionState.CONNECTED;
        }

        public void phase(ConnectionPhase phase) {
            if (isConnecting()) {
                LiveSession.this.phase = Objects.requireNonNull(phase, "phase");
                listener.onPhaseChanged(id, phase);
            }
        }

        /** Invoke only after the platform has explicitly accepted the join. */
        public void acknowledged(String resolvedRoom, LiveRoomStatus initialStatus) {
            if (current != this || state == ConnectionState.CONNECTED) {
                return;
            }
            String resolved = Objects.requireNonNull(resolvedRoom, "resolvedRoom").strip();
            if (resolved.isEmpty() || (roomId != null && !roomId.equals(resolved))) {
                fail(LiveConnectionException.Reason.PROTOCOL);
                return;
            }
            roomId = resolved;
            status = Objects.requireNonNull(initialStatus, "initialStatus");
            transition(ConnectionState.CONNECTED);
            listener.onRoomStatus(id, roomId, status);
            joined.complete(null);
        }

        public void updateRoomStatus(LiveRoomStatus next) {
            if (current == this && state == ConnectionState.CONNECTED && status != next) {
                status = Objects.requireNonNull(next, "next");
                listener.onRoomStatus(id, roomId, status);
            }
        }

        public void accept(LiveEvent event) {
            if (current != this || state != ConnectionState.CONNECTED) {
                return;
            }
            var metadata = event.metadata();
            if (platform == metadata.platform() && roomId.equals(metadata.roomId())) {
                listener.onEvent(id, event);
            }
        }

        /** Invalidate this attempt immediately, before scheduling any retry delay. */
        public Optional<Attempt> retry() {
            if (current != this) {
                return Optional.empty();
            }
            current = new Attempt();
            transition(ConnectionState.RECONNECTING);
            return Optional.of(current);
        }

        /** Publish only for the replacement attempt, never for its predecessor. */
        public void waitingToRetry(ReconnectInfo info) {
            if (current != this || state != ConnectionState.RECONNECTING) return;
            phase(ConnectionPhase.WAITING_TO_RETRY);
            listener.onReconnectScheduled(id, Objects.requireNonNull(info));
        }

        public void fail(LiveConnectionException.Reason reason) {
            fail(reason, false);
        }

        public void fail(LiveConnectionException.Reason reason, boolean retriesExhausted) {
            if (current != this) {
                return;
            }
            var failure = new LiveConnectionException(reason, retriesExhausted);
            current = null;
            transition(ConnectionState.FAILED);
            listener.onFailure(id, reason, retriesExhausted);
            joined.completeExceptionally(failure);
        }
    }
}
