package com.r7trztrz.roachopia.core.live;

/**
 * A successful join, including a retry, synchronizes state without implying a broadcast just started.
 *
 * @author Simon Tian
 */
public enum RoomStatusSource {
    INITIAL_SYNC,
    NOTIFICATION
}
