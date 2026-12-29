package com.r7trztrz.roachopia.bilibili.room;

import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Explicitly opt in with a numeric room ID to check public room lookup only.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.test.room", matches = "[1-9][0-9]{0,18}")
class RoomDiscoveryLiveTest {
    @Test
    void resolvesPublicRoom() throws Exception {
        String requested = System.getProperty("roachopia.test.room");
        var room = new RoomDiscovery(new BilibiliHttpClient()).resolve(requested);
        assertEquals(Long.parseLong(requested), room.requestedRoomId());
        assertTrue(room.roomId() > 0);
        System.out.println(room + " ownerUidPresent=" + room.ownerUid().isPresent());
    }
}
