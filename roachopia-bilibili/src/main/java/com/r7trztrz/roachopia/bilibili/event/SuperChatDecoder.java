package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;
import com.r7trztrz.roachopia.core.interaction.event.SuperChatInfo;

import java.time.Instant;
import java.util.Optional;

/**
 * Reads both language variants without retaining the JSON or deleted messages.
 *
 * @author Simon Tian
 */
final class SuperChatDecoder {
    static final String DELETE = "SUPER_CHAT_MESSAGE_DELETE";
    private static final int MAX_ID_LENGTH = 128;

    private SuperChatDecoder() {}

    static CommandPayload decode(String name, JsonNode data) {
        if (DELETE.equals(name)) return CommandPayload.Empty.INSTANCE;
        long yuan = positive(data.path("price"));
        if (yuan == 0) return CommandPayload.Empty.INSTANCE;

        long uid = positive(data.path("uid"));
        var user = uid == 0 ? LiveUser.anonymous() : LiveUser.identified("uid:" + uid, nickname(data));
        long seconds = positive(data.path("start_time"));
        var time = seconds >= 1_000_000_000 && seconds < 253_402_300_800L
                ? Optional.of(Instant.ofEpochSecond(seconds)) : Optional.<Instant>empty();
        var info = new SuperChatInfo(Optional.ofNullable(data.path("message").textValue()));
        return new SuperChatPayload(identifier(data.path("id")), yuan, user, time, info);
    }

    private static String nickname(JsonNode data) {
        String name = data.path("user_info").path("uname").textValue();
        if (name == null || name.isBlank()) name = data.path("uinfo").path("base").path("name").textValue();
        return name == null || name.isBlank() ? data.path("uname").textValue() : name;
    }

    private static long positive(JsonNode node) {
        return node.isIntegralNumber() && node.canConvertToLong() && node.longValue() > 0 ? node.longValue() : 0;
    }

    private static Optional<String> identifier(JsonNode node) {
        if (!node.isTextual() && !node.isIntegralNumber()) return Optional.empty();
        String id = node.asText().strip();
        if (id.isEmpty() || id.length() > MAX_ID_LENGTH || id.startsWith("-")) return Optional.empty();
        if (id.matches("[0-9]+")) id = id.replaceFirst("^0+", "");
        return id.isEmpty() ? Optional.empty() : Optional.of(id);
    }
}
