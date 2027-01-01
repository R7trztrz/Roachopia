package com.r7trztrz.roachopia.bilibili.auth.room;

import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.util.Objects;
import java.util.Optional;

/**
 * Local restrictions on authenticated access after a successful platform lookup.
 *
 * @author Simon Tian
 */
public enum RoomAccessPolicy {
    PRODUCTION, DEVELOPMENT;

    public Optional<Reason> rejection(RoomOwnership ownership) {
        Objects.requireNonNull(ownership);
        if (this == DEVELOPMENT || ownership == RoomOwnership.OWNED) return Optional.empty();
        return Optional.of(ownership == RoomOwnership.OTHER_OWNER
                ? Reason.ROOM_NOT_OWNED : Reason.ROOM_OWNERSHIP_UNKNOWN);
    }
}
