package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Validate all explicit room identifiers before allowing a broadcast notification through.
 * An empty payload preserves the command name for malformed notification statistics.
 *
 * @author Simon Tian
 */
final class RoomStatusDecoder {
    private static final List<String> FIELDS = List.of("roomid", "room_id", "roomId");
    private static final Pattern POSITIVE_ID = Pattern.compile("[1-9][0-9]{0,18}");

    private RoomStatusDecoder() {}

    static CommandPayload decode(String name, JsonNode root) {
        String room = null;
        for (var container : List.of(root, root.path("data"))) {
            for (String field : FIELDS) {
                var value = container.get(field);
                if (value == null) continue;
                if (!value.isIntegralNumber() && !value.isTextual()) return CommandPayload.Empty.INSTANCE;
                String id = value.asText();
                if (!POSITIVE_ID.matcher(id).matches()
                        || room != null && !room.equals(id)) return CommandPayload.Empty.INSTANCE;
                try {
                    Long.parseLong(id);
                } catch (NumberFormatException overflow) {
                    return CommandPayload.Empty.INSTANCE;
                }
                room = id;
            }
        }
        var status = switch (name) {
            case "LIVE" -> LiveRoomStatus.LIVE;
            case "PREPARING" -> LiveRoomStatus.OFFLINE;
            default -> throw new IllegalArgumentException("Unexpected room command");
        };
        return new BilibiliCommand.RoomStatus(status, Optional.ofNullable(room));
    }
}
