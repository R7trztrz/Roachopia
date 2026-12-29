package com.r7trztrz.roachopia.bilibili.room;

import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Validated Bilibili WebSocket destination. The scheme and path are fixed by
 * the adapter and cannot be supplied by the response.
 *
 * @author Simon Tian
 */
public record ChannelEndpoint(String host, int port) {
    private static final Pattern HOST = Pattern.compile(
            "(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+bilibili\\.com",
            Pattern.CASE_INSENSITIVE);

    public ChannelEndpoint {
        Objects.requireNonNull(host, "host");
        if (!valid(host, port)) {
            throw new IllegalArgumentException("Invalid Bilibili WebSocket endpoint");
        }
        host = host.toLowerCase(Locale.ROOT);
    }

    static boolean valid(String host, int port) {
        return port >= 1 && port <= 65535 && host != null && host.length() <= 253 && HOST.matcher(host).matches();
    }

    public URI uri() {
        return URI.create("wss://" + host + ":" + port + "/sub");
    }
}
