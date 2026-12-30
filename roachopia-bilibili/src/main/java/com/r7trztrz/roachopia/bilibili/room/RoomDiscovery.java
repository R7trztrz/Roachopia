package com.r7trztrz.roachopia.bilibili.room;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Objects;
import java.util.OptionalLong;

/**
 * Resolves numeric Bilibili room references on a background task. This lookup
 * is independent of the connected account and never starts a WebSocket.
 *
 * @author Simon Tian
 */
public final class RoomDiscovery {
    private static final URI API = URI.create("https://api.live.bilibili.com/room/v1/Room/room_init");
    private static final int ROOM_NOT_FOUND = 60004;
    private final BilibiliHttpClient http;
    private final URI endpoint;

    public RoomDiscovery(BilibiliHttpClient http) {
        this(http, API);
    }

    /** Package-scoped endpoint override for the loopback integration tests. */
    RoomDiscovery(BilibiliHttpClient http, URI endpoint) {
        this.http = Objects.requireNonNull(http, "http");
        this.endpoint = Objects.requireNonNull(endpoint, "endpoint");
    }

    public RoomInfo resolve(String roomId) throws BilibiliApiException, InterruptedException {
        return resolve(roomId, BilibiliHttpClient.REQUEST_TIMEOUT);
    }

    public RoomInfo resolve(String roomId, Duration remaining) throws BilibiliApiException, InterruptedException {
        long requested = parseRoomId(roomId);
        var request = HttpRequest.newBuilder(URI.create(endpoint + "?id=" + requested))
                .header("Referer", "https://live.bilibili.com/" + requested)
                .GET().build();
        try {
            return parse(requested, http.get(request, remaining).path("data"));
        } catch (BilibiliApiException failure) {
            if (failure.platformCode().orElse(0) == ROOM_NOT_FOUND) {
                throw failure.withReason(Reason.ROOM_NOT_FOUND);
            }
            throw failure;
        }
    }

    static long parseRoomId(String input) {
        String value = Objects.requireNonNull(input, "roomId").strip();
        if (value.matches("[1-9][0-9]{0,18}")) {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException overflow) {
                // Report the same sanitized error for all unsupported input.
            }
        }
        throw new IllegalArgumentException("Expected a positive numeric Bilibili room ID");
    }

    /** Only the canonical ID is authoritative. The short ID may be absent or zero. */
    static RoomInfo parse(long requested, JsonNode data) throws BilibiliApiException {
        var id = data.path("room_id");
        var status = data.path("live_status");
        if (!id.isIntegralNumber() || !id.canConvertToLong() || id.longValue() <= 0
                || !status.isIntegralNumber() || !status.canConvertToInt()) {
            throw BilibiliApiException.invalidResponse();
        }
        var broadcast = switch (status.intValue()) {
            case 0 -> LiveRoomStatus.OFFLINE;
            case 1 -> LiveRoomStatus.LIVE;
            case 2 -> LiveRoomStatus.REPLAY;
            default -> LiveRoomStatus.UNKNOWN;
        };
        var uid = data.path("uid");
        OptionalLong owner = OptionalLong.empty();
        if (!uid.isMissingNode() && !uid.isNull()) {
            if (!uid.isIntegralNumber() || !uid.canConvertToLong() || uid.longValue() < 0) {
                throw BilibiliApiException.invalidResponse();
            }
            if (uid.longValue() > 0) {
                owner = OptionalLong.of(uid.longValue());
            }
        }
        return new RoomInfo(requested, id.longValue(), broadcast, owner);
    }
}
