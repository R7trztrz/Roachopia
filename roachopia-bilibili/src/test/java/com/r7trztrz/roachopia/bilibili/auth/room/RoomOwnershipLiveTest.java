package com.r7trztrz.roachopia.bilibili.auth.room;

import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.bilibili.room.RoomDiscovery;
import com.r7trztrz.roachopia.bilibili.room.RoomReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Opt-in public lookup with a synthetic identity. Never print broadcaster or session identifiers.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.test.ownerRoom", matches = "[1-9][0-9]{0,18}")
@EnabledIfSystemProperty(named = "roachopia.test.otherRoom", matches = "[1-9][0-9]{0,18}")
class RoomOwnershipLiveTest {
    @Test void comparePublicRoomsWithoutLoggingIn() throws Exception {
        var rooms = new RoomDiscovery(new BilibiliHttpClient());
        var primary = rooms.resolve(RoomReference.normalize(System.getProperty("roachopia.test.ownerRoom")));
        var account = new SessionIdentitySnapshot(UUID.randomUUID(), Long.toString(primary.ownerUid().orElseThrow()));
        var canonical = rooms.resolve(Long.toString(primary.roomId()));
        var other = rooms.resolve(RoomReference.normalize("https://live.bilibili.com/"
                + System.getProperty("roachopia.test.otherRoom") + "?live_from=86001"));
        var ownResult = RoomOwnershipVerifier.verify(account, canonical);
        var otherResult = RoomOwnershipVerifier.verify(account, other);
        assertEquals(RoomOwnership.OWNED, ownResult.ownership());
        assertEquals(RoomOwnership.OTHER_OWNER, otherResult.ownership());
        assertTrue(RoomAccessPolicy.PRODUCTION.rejection(otherResult.ownership()).isPresent());
        assertTrue(RoomAccessPolicy.DEVELOPMENT.rejection(otherResult.ownership()).isEmpty());
        System.out.printf("LIVE_ROOM owner=%s/%s other=%s/%s%n", ownResult.ownership(), ownResult.status(),
                otherResult.ownership(), otherResult.status());
    }
}
