package com.r7trztrz.roachopia.bilibili.auth.room;

import com.r7trztrz.roachopia.core.live.LiveRoomStatus;

import java.util.Objects;
import java.util.UUID;

/**
 * One lookup for one session. Never reuse this decision across connection attempts.
 *
 * @author Simon Tian
 */
public record RoomOwnershipResult(UUID sessionId, long roomId, LiveRoomStatus status, RoomOwnership ownership) {
    public RoomOwnershipResult {
        Objects.requireNonNull(sessionId);
        Objects.requireNonNull(status);
        Objects.requireNonNull(ownership);
        if (roomId <= 0) throw new IllegalArgumentException("Invalid room");
    }

    @Override public String toString() { return "RoomOwnershipResult[" + ownership + "]"; }
}
