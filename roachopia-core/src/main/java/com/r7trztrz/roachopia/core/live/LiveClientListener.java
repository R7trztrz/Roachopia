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

    /** Includes the resolved room ID, which may differ from a requested alias. */
    void onRoomStatus(UUID sessionId, String roomId, LiveRoomStatus status);

    void onEvent(UUID sessionId, LiveEvent event);

    /** Report a terminal failure even if the initial connection already succeeded. */
    void onFailure(UUID sessionId, LiveConnectionException.Reason reason);
}
