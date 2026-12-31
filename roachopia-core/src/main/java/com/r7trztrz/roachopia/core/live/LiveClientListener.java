package com.r7trztrz.roachopia.core.live;

import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;

import java.util.UUID;

/**
 * Ordered notifications on the client's dispatch thread. Return promptly and
 * retain the session ID when queuing work for another thread. Callbacks must
 * not throw or synchronously re-enter the session.
 *
 * @author Simon Tian
 */
public interface LiveClientListener {
    void onStateChanged(UUID sessionId, ConnectionState state);

    /** Optional progress notification, never a substitute for a join acknowledgement. */
    default void onPhaseChanged(UUID sessionId, ConnectionPhase phase) {
    }

    /** A single notification per scheduled attempt, scoped to the current session. */
    default void onReconnectScheduled(UUID sessionId, ReconnectInfo info) {}

    /** Retains the actual reason even when the retry budget is exhausted. */
    default void onFailure(UUID sessionId, LiveConnectionException.Reason reason, boolean retriesExhausted) {
        onFailure(sessionId, reason);
    }

    /** Includes the resolved room ID, which may differ from a requested alias. */
    void onRoomStatus(UUID sessionId, String roomId, LiveRoomStatus status);

    /** Source-aware observers can distinguish a fresh snapshot from a live transition. */
    default void onRoomStatus(UUID sessionId, String roomId, LiveRoomStatus status, RoomStatusSource source) {
        onRoomStatus(sessionId, roomId, status);
    }

    void onEvent(UUID sessionId, LiveEvent event);

    /** Report a terminal failure even if the initial connection already succeeded. */
    void onFailure(UUID sessionId, LiveConnectionException.Reason reason);
}
