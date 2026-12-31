package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.interaction.event.GuardLevel;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;

import static com.r7trztrz.roachopia.bilibili.event.GuardPayload.Source.*;

/**
 * Normalizes guard wire amounts without matching, reserving or settling any order.
 *
 * @author Simon Tian
 */
final class GuardDecoder {
    private static final int MAX_ID_LENGTH = 128;

    private GuardDecoder() {}

    static CommandPayload decode(String name, JsonNode data) {
        return switch (name) {
            case "GUARD_BUY" -> parse(PURCHASE, data, data, data);
            case "USER_TOAST_MSG" -> parse(RECEIPT_V1, data, data, data);
            case "USER_TOAST_MSG_V2" -> parse(RECEIPT_V2, data.path("guard_info"),
                    data.path("pay_info"), data.path("sender_uinfo"));
            default -> CommandPayload.Empty.INSTANCE;
        };
    }

    private static CommandPayload parse(GuardPayload.Source source, JsonNode guard, JsonNode pay, JsonNode sender) {
        var level = level(guard.path("guard_level"));
        long price = positive(pay.path("price"));
        long quantity = pay.has("num") ? positive(pay.path("num")) : 1;
        if (level == null || quantity == 0 || price == 0) return CommandPayload.Empty.INSTANCE;

        // V2 already quotes the complete order. Never multiply that price again.
        long total;
        try {
            total = source == RECEIPT_V2 ? price : Math.multiplyExact(price, quantity);
        } catch (ArithmeticException overflow) {
            return CommandPayload.Empty.INSTANCE;
        }
        long uid = positive(sender.path("uid"));
        String nickname = source == RECEIPT_V2 ? sender.path("base").path("name").textValue()
                : sender.path("username").textValue();
        var user = uid == 0 ? LiveUser.anonymous() : LiveUser.identified("uid:" + uid, nickname);
        long start = positive(guard.path("start_time"));
        // Membership start is separate from the message reception time.
        var time = start > 0 && start < 253_402_300_800L
                ? Optional.of(Instant.ofEpochSecond(start)) : Optional.<Instant>empty();
        var unit = Optional.ofNullable(pay.path("unit").textValue()).map(String::strip).filter(s -> !s.isEmpty());
        var id = identifier(pay.path(source == PURCHASE ? "order_id" : "payflow_id"));
        var listed = source == PURCHASE ? OptionalLong.of(price) : OptionalLong.empty();
        return new GuardPayload(source, id, user, level, time, quantity, unit, listed, total);
    }

    private static GuardLevel level(JsonNode node) {
        if (!node.isIntegralNumber() || !node.canConvertToInt()) return null;
        return switch (node.intValue()) {
            case 1 -> GuardLevel.GOVERNOR;
            case 2 -> GuardLevel.ADMIRAL;
            case 3 -> GuardLevel.CAPTAIN;
            default -> null;
        };
    }

    private static long positive(JsonNode node) {
        return node.isIntegralNumber() && node.canConvertToLong() && node.longValue() > 0 ? node.longValue() : 0;
    }

    private static Optional<String> identifier(JsonNode node) {
        if (!node.isTextual() && !node.isIntegralNumber()) return Optional.empty();
        String id = node.asText().strip();
        if (id.isEmpty() || id.length() > MAX_ID_LENGTH || id.startsWith("-") || id.matches("0+")) {
            return Optional.empty();
        }
        return Optional.of(id);
    }
}
