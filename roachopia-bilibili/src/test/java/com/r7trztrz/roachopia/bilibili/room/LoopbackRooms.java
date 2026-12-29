package com.r7trztrz.roachopia.bilibili.room;

import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;

import java.net.URI;

/**
 * Exposes only the test endpoint constructor to cross-package lifecycle tests.
 *
 * @author Simon Tian
 */
public final class LoopbackRooms {
    private LoopbackRooms() {
    }

    public static RoomDiscovery at(BilibiliHttpClient http, int port) {
        return new RoomDiscovery(http, URI.create("http://127.0.0.1:" + port + "/room"));
    }
}
