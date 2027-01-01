package com.r7trztrz.roachopia.bilibili.auth.account;

import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.bilibili.room.RoomDiscovery;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Opt-in public round trip. Never include the owner UID in test output.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.test.ownerRoom", matches = "[1-9][0-9]{0,18}")
class AccountRoomDiscoveryLiveTest {
    @Test
    void resolvesKnownRoomViaOwner() throws Exception {
        var initial = new RoomDiscovery(new BilibiliHttpClient()).resolve(System.getProperty("roachopia.test.ownerRoom"));
        var suggestion = new AccountRoomDiscovery().find(initial.ownerUid().orElseThrow());
        assertTrue(suggestion.orElseThrow().equals(Long.toString(initial.roomId())));
    }
}
