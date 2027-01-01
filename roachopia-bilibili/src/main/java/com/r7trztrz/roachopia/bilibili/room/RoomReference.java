package com.r7trztrz.roachopia.bilibili.room;

import java.util.regex.Pattern;

/**
 * Normalize a pasted public link before the numeric-only discovery boundary.
 * Only the decimal identifier survives; no input URI is ever requested.
 *
 * @author Simon Tian
 */
public final class RoomReference {
    private static final Pattern LINK = Pattern.compile(
            "https?://live\\.bilibili\\.com/([1-9][0-9]{0,18})/?(?:[?#]\\S*)?", Pattern.CASE_INSENSITIVE);

    private RoomReference() {}

    public static String normalize(String input) {
        var value = input.strip();
        var link = LINK.matcher(value);
        return Long.toString(RoomDiscovery.parseRoomId(link.matches() ? link.group(1) : value));
    }
}
