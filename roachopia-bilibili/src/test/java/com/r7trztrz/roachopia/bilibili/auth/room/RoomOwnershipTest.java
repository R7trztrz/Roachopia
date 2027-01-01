package com.r7trztrz.roachopia.bilibili.auth.room;

import com.r7trztrz.roachopia.bilibili.room.RoomInfo;
import com.r7trztrz.roachopia.bilibili.room.RoomReference;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;
import org.junit.jupiter.api.Test;

import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercise the entire policy matrix independently of broadcast state and short IDs.
 *
 * @author Simon Tian
 */
class RoomOwnershipTest {
    @Test void relationshipsAndPolicies() {
        var identity = new SessionIdentitySnapshot(UUID.randomUUID(), "42");
        for (var status : LiveRoomStatus.values()) {
            for (long uid : new long[]{42, 43, 0}) {
                var room = new RoomInfo(1, 234, status, uid == 0 ? OptionalLong.empty() : OptionalLong.of(uid));
                var result = RoomOwnershipVerifier.verify(identity, room);
                assertEquals(234, result.roomId());
                assertEquals(status, result.status());
                assertEquals(identity.sessionId(), result.sessionId());
                assertEquals(uid == 42 ? RoomOwnership.OWNED : uid == 43 ? RoomOwnership.OTHER_OWNER
                        : RoomOwnership.UNKNOWN, result.ownership());
                assertTrue(RoomAccessPolicy.DEVELOPMENT.rejection(result.ownership()).isEmpty());
                assertEquals(uid == 42 ? null : uid == 43 ? Reason.ROOM_NOT_OWNED : Reason.ROOM_OWNERSHIP_UNKNOWN,
                        RoomAccessPolicy.PRODUCTION.rejection(result.ownership()).orElse(null));
            }
        }
    }

    @Test void normalizeOnlyStandardRoomReferences() {
        for (var input : new String[]{" 1695 ", "https://live.bilibili.com/1695?live_from=86001&x=a",
                "http://live.bilibili.com/1695/", "https://LIVE.BILIBILI.COM/1695#chat"}) {
            assertEquals("1695", RoomReference.normalize(input));
        }
        for (var input : new String[]{"", "0", "01", "1?x=y", "9223372036854775808",
                "https://live.bilibili.com@invalid.test/42", "https://live.bilibili.com.test/42",
                "https://live.bilibili.com/42/other", "https://live.bilibili.com/%34"}) {
            assertThrows(IllegalArgumentException.class, () -> RoomReference.normalize(input));
        }
    }
}
