package com.r7trztrz.roachopia.bilibili.auth.room;

import com.r7trztrz.roachopia.bilibili.room.RoomInfo;

/**
 * Compare only the current broadcaster UID. Room aliases and profile suggestions are not evidence.
 *
 * @author Simon Tian
 */
public final class RoomOwnershipVerifier {
    private RoomOwnershipVerifier() {}

    public static RoomOwnershipResult verify(SessionIdentitySnapshot identity, RoomInfo room) {
        var owner = room.ownerUid();
        var relation = owner.isEmpty() ? RoomOwnership.UNKNOWN
                : identity.userId().equals(Long.toString(owner.getAsLong()))
                ? RoomOwnership.OWNED : RoomOwnership.OTHER_OWNER;
        return new RoomOwnershipResult(identity.sessionId(), room.roomId(), room.status(), relation);
    }
}
