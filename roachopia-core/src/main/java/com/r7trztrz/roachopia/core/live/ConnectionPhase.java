package com.r7trztrz.roachopia.core.live;

/**
 * Observable progress within CONNECTING or RECONNECTING, independent of room status.
 *
 * @author Simon Tian
 */
public enum ConnectionPhase {
    RESOLVING_ROOM,
    PREPARING_CHANNEL,
    OPENING_SOCKET,
    WAITING_FOR_ACK,
    WAITING_TO_RETRY
}
