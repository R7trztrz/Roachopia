package com.r7trztrz.roachopia.bilibili.auth.account;

import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Optional;

/**
 * Anonymous, best-effort account lookup. A suggestion never authorizes a connection.
 *
 * @author Simon Tian
 */
public final class AccountRoomDiscovery {
    private static final String ENDPOINT = "https://api.live.bilibili.com/room/v1/Room/getRoomInfoOld?mid=";
    private final BilibiliHttpClient http = new BilibiliHttpClient();

    public Optional<String> find(long uid) throws InterruptedException {
        if (uid <= 0) return Optional.empty();
        var request = HttpRequest.newBuilder(URI.create(ENDPOINT + uid)).timeout(Duration.ofSeconds(8)).build();
        try {
            var data = http.get(request).path("data");
            var room = data.path("roomid");
            if (data.path("roomStatus").asInt(1) == 0 || !room.isIntegralNumber()
                    || !room.canConvertToLong() || room.longValue() <= 0) return Optional.empty();
            return Optional.of(Long.toString(room.longValue()));
        } catch (BilibiliApiException unavailable) {
            return Optional.empty();
        }
    }
}
