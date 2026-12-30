package com.r7trztrz.roachopia.core.live;

/**
 * Connection lifecycle, independent of whether the host is broadcasting.
 *
 * @author Simon Tian
 */
public enum ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTING,
    FAILED
}
