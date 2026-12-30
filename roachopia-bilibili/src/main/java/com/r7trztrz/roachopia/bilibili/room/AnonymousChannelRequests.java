package com.r7trztrz.roachopia.bilibili.room;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Prepares a fresh anonymous channel lookup for the canonical room.
 * Navigation and channel discovery share the same attempt deadline.
 *
 * @author Simon Tian
 */
public final class AnonymousChannelRequests implements ChannelDiscovery.RequestFactory {
    private static final String CHANNEL = "https://api.live.bilibili.com/xlive/web-room/v1/index/getDanmuInfo";
    private static final String ORIGIN = "https://live.bilibili.com";
    private final BilibiliHttpClient http;

    public AnonymousChannelRequests(BilibiliHttpClient http) {
        this.http = Objects.requireNonNull(http, "http");
    }

    @Override
    public HttpRequest create(long roomId, Supplier<Duration> remaining)
            throws BilibiliApiException, InterruptedException {
        var navigation = http.guestNavigation(remaining.get());
        return prepare(roomId, navigation, Instant.now());
    }

    static HttpRequest prepare(long roomId, JsonNode navigation, Instant now) throws BilibiliApiException {
        Wbi.Keys keys;
        try {
            keys = Wbi.parseNav(navigation);
        } catch (IllegalStateException invalid) {
            throw BilibiliApiException.invalidResponse();
        }
        var parameters = Map.of("id", Long.toString(roomId), "type", "0");
        var query = Wbi.query(Wbi.sign(parameters, keys, now.getEpochSecond()));
        return HttpRequest.newBuilder(URI.create(CHANNEL + "?" + query))
                .header("Origin", ORIGIN)
                .header("Referer", ORIGIN + "/" + roomId)
                .GET().build();
    }
}
