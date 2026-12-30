package com.r7trztrz.roachopia.bilibili.room;

import com.r7trztrz.roachopia.bilibili.connection.ConnectionPlan;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;

import java.net.URI;
import java.util.List;
import java.util.OptionalLong;

/**
 * Exposes only the test endpoint constructor to cross-package lifecycle tests.
 *
 * @author Simon Tian
 */
public final class LoopbackRooms {
    private LoopbackRooms() {
    }

    public static ConnectionPlan plan() {
        var room = new RoomInfo(7, 42, LiveRoomStatus.OFFLINE, OptionalLong.empty());
        var endpoint = new ChannelEndpoint("fixture.bilibili.com", 443);
        return new ConnectionPlan(room, new ChannelInfo(42, List.of(endpoint), "fixture"), endpoint);
    }

    public static RoomDiscovery at(BilibiliHttpClient http, int port) {
        return new RoomDiscovery(http, URI.create("http://127.0.0.1:" + port + "/room"));
    }
}
