package com.r7trztrz.roachopia.bilibili.room;

import java.util.List;
import java.util.Objects;

/**
 * One attempt's connection material. Keep this object inside the adapter and
 * discard it after use. Never include its token in a URI, event or diagnostic.
 *
 * @author Simon Tian
 */
public final class ChannelInfo {
    static final int MAX_ENDPOINTS = 32;

    private final long roomId;
    private final List<ChannelEndpoint> endpoints;
    private final String token;

    ChannelInfo(long roomId, List<ChannelEndpoint> endpoints, String token) {
        this.endpoints = List.copyOf(endpoints);
        this.token = Objects.requireNonNull(token, "token");
        if (roomId <= 0 || this.endpoints.isEmpty() || this.endpoints.size() > MAX_ENDPOINTS || token.isBlank()) {
            throw new IllegalArgumentException("Invalid channel information");
        }
        this.roomId = roomId;
    }

    public long roomId() {
        return roomId;
    }

    public List<ChannelEndpoint> endpoints() {
        return endpoints;
    }

    /** Zero selects the first host. The retry policy owns the attempt counter. */
    public ChannelEndpoint endpointForAttempt(int attempt) {
        if (attempt < 0) {
            throw new IllegalArgumentException("Attempt index must be non-negative");
        }
        return endpoints.get(attempt % endpoints.size());
    }

    /** A refreshed host list may put the last failed endpoint at the next index. */
    public ChannelEndpoint endpointForAttempt(int attempt, ChannelEndpoint previous) {
        var selected = endpointForAttempt(attempt);
        if (!selected.equals(previous)) return selected;
        int start = attempt % endpoints.size();
        for (int offset = 1; offset < endpoints.size(); offset++) {
            var alternative = endpoints.get((start + offset) % endpoints.size());
            if (!alternative.equals(previous)) return alternative;
        }
        return selected;
    }

    public String token() {
        return token;
    }

    @Override
    public String toString() {
        return "ChannelInfo[roomId=" + roomId + ", endpointCount=" + endpoints.size() + "]";
    }
}
