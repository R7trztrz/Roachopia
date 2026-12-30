package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;

import java.time.Instant;
import java.util.Optional;

/**
 * Reads only chat text, sender and platform time from the DANMU_MSG envelope.
 * Missing or untrusted identity must not discard otherwise valid text.
 *
 * @author Simon Tian
 */
final class DanmakuParser {
    private DanmakuParser() {}

    static Optional<BilibiliCommand.Chat> parse(JsonNode root) {
        var info = root.path("info");
        String content = info.path(1).textValue();
        if (content == null || content.isBlank()) return Optional.empty();

        var sender = info.path(2);
        var uid = sender.path(0);
        var user = uid.isIntegralNumber() && uid.canConvertToLong() && uid.longValue() > 0
                ? LiveUser.identified("uid:" + uid.longValue(), sender.path(1).textValue())
                : LiveUser.anonymous();

        // Accept Unix milliseconds in the modern four-digit-year range. Do not
        // infer units from a seconds value or compare independent platform clocks.
        var time = info.path(0).path(4);
        long millis = time.isIntegralNumber() && time.canConvertToLong() ? time.longValue() : 0;
        Optional<Instant> occurredAt = millis >= 1_000_000_000_000L && millis < 253_402_300_800_000L
                ? Optional.of(Instant.ofEpochMilli(millis)) : Optional.empty();
        return Optional.of(new BilibiliCommand.Chat(content, user, occurredAt));
    }
}
