package com.r7trztrz.roachopia.bilibili.room;

import com.r7trztrz.roachopia.core.live.LiveRoomStatus;

import java.util.Objects;
import java.util.OptionalLong;

/**
 * A public room snapshot. Route events by the canonical room ID. An owner UID
 * describes the room and does not grant an authenticated user access to it.
 *
 * @author Simon Tian
 */
public record RoomInfo(long requestedRoomId, long roomId, LiveRoomStatus status, OptionalLong ownerUid) {
    public RoomInfo {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(ownerUid, "ownerUid");
        if (requestedRoomId <= 0 || roomId <= 0 || (ownerUid.isPresent() && ownerUid.getAsLong() <= 0)) {
            throw new IllegalArgumentException("Room and owner identifiers must be positive");
        }
    }

    @Override
    public String toString() {
        return "RoomInfo[requestedRoomId=" + requestedRoomId + ", roomId=" + roomId + ", status=" + status + "]";
    }
}
