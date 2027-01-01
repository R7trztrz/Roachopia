package com.r7trztrz.roachopia.bilibili.room;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;

import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Fetches fresh connection material for a resolved room on the background task.
 * Each response supplies both the token and the ordered set of eligible hosts.
 *
 * @author Simon Tian
 */
public final class ChannelDiscovery {
    /**
     * Trusted adapter boundary for preparing a new request with the current identity
     * and remaining initialization time. No user-supplied URL enters this API.
     *
     * @author Simon Tian
     */
    @FunctionalInterface
    public interface RequestFactory {
        HttpRequest create(long roomId, Supplier<Duration> remaining)
                throws BilibiliApiException, InterruptedException;
    }

    private final BilibiliHttpClient http;
    private final RequestFactory requests;

    public ChannelDiscovery(BilibiliHttpClient http, RequestFactory requests) {
        this.http = Objects.requireNonNull(http, "http");
        this.requests = Objects.requireNonNull(requests, "requests");
    }

    public ChannelInfo resolve(RoomInfo room) throws BilibiliApiException, InterruptedException {
        return resolve(room, () -> BilibiliHttpClient.REQUEST_TIMEOUT);
    }

    /** Read the remaining time after request preparation, which can itself take time. */
    public ChannelInfo resolve(RoomInfo room, Supplier<Duration> remaining)
            throws BilibiliApiException, InterruptedException {
        long roomId = room.roomId();
        var request = requests.create(roomId, remaining);
        return parse(roomId, http.get(request, remaining.get()).path("data"));
    }

    public static ChannelInfo parse(long roomId, JsonNode data) throws BilibiliApiException {
        String token = data.path("token").textValue();
        var hosts = data.path("host_list");
        if (token == null || token.isBlank() || !hosts.isArray()) {
            throw BilibiliApiException.invalidResponse();
        }

        // A stale or malformed entry must not hide a later usable server.
        var endpoints = new LinkedHashSet<ChannelEndpoint>();
        for (var entry : hosts) {
            String host = entry.path("host").textValue();
            var port = entry.path("wss_port");
            if (!port.isIntegralNumber() || !port.canConvertToInt() || !ChannelEndpoint.valid(host, port.intValue())) {
                continue;
            }
            endpoints.add(new ChannelEndpoint(host, port.intValue()));
            if (endpoints.size() == ChannelInfo.MAX_ENDPOINTS) {
                break;
            }
        }
        if (endpoints.isEmpty()) {
            throw BilibiliApiException.invalidResponse();
        }
        return new ChannelInfo(roomId, List.copyOf(endpoints), token);
    }
}
