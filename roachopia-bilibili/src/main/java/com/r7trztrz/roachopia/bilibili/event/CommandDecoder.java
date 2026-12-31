package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.bilibili.protocol.Packet;

import java.io.IOException;
import java.time.Instant;

import static com.r7trztrz.roachopia.bilibili.event.BilibiliCommand.Type.*;

/**
 * Parses one business envelope on the network worker. A bad command is a
 * local result, never a transport error or a reason to discard its siblings.
 *
 * @author Simon Tian
 */
public final class CommandDecoder {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private CommandDecoder() {}

    public static BilibiliCommand decode(Packet packet, Instant receivedAt) {
        var body = packet.body();
        byte[] bytes = new byte[body.remaining()];
        body.get(bytes);
        try {
            var root = JSON.readTree(bytes);
            String raw = root.path("cmd").textValue();
            if (raw != null) {
                int suffix = raw.indexOf(':');
                String name = suffix < 0 ? raw : raw.substring(0, suffix);
                if (!name.isBlank()) {
                    var type = classify(name);
                    return new BilibiliCommand(type, name, receivedAt,
                            switch (type) {
                                case ROOM_STATUS -> RoomStatusDecoder.decode(name, root);
                                case DANMAKU -> DanmakuParser.parse(root);
                                case SUPER_CHAT -> SuperChatDecoder.decode(name, root.path("data"));
                                case INTERACTIVE -> InteractiveDecoder.decode(root.path("data"));
                                case GUARD -> GuardDecoder.decode(name, root.path("data"));
                                case GIFT -> name.equals("SEND_GIFT") ? GiftV1Decoder.decode(root.path("data"))
                                        : GiftV2Decoder.decode(root.path("data"));
                                default -> CommandPayload.Empty.INSTANCE;
                            });
                }
            }
        } catch (IOException invalid) {
            // Parser exceptions can contain provider data. Report only the category.
        }
        return new BilibiliCommand(MALFORMED, "", receivedAt, CommandPayload.Empty.INSTANCE);
    }

    private static BilibiliCommand.Type classify(String name) {
        return switch (name) {
            case "DANMU_MSG" -> DANMAKU;
            case "SEND_GIFT", "SEND_GIFT_V2" -> GIFT;
            case "COMBO_SEND" -> COMBO;
            case "SUPER_CHAT_MESSAGE", "SUPER_CHAT_MESSAGE_JPN", "SUPER_CHAT_MESSAGE_DELETE" -> SUPER_CHAT;
            case "GUARD_BUY", "USER_TOAST_MSG", "USER_TOAST_MSG_V2" -> GUARD;
            case "REVENUE_DISPLAY_EFFECT" -> INTERACTIVE;
            case "LIVE", "PREPARING" -> ROOM_STATUS;
            case "LOG_IN_NOTICE" -> NOTICE;
            default -> UNKNOWN;
        };
    }
}
