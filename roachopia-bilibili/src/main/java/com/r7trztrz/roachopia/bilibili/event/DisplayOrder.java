package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.OrderKey;

/**
 * Only a matching send ID and interactive payment transaction identify this display effect.
 *
 * @author Simon Tian
 */
record DisplayOrder(OrderKey key) implements CommandPayload {
    private static final String PREFIX = "interactive_pay:";

    static CommandPayload decode(JsonNode data) {
        var effects = data.path("revenue_display_effect");
        var sender = data.path("send_id");
        if (!effects.isArray() || effects.size() != 1 || !(sender.isTextual() || sender.isIntegralNumber())) {
            return CommandPayload.Empty.INSTANCE;
        }
        String raw = sender.asText();
        String id = raw.startsWith(PREFIX) ? raw.substring(PREFIX.length()) : raw;
        if (!id.matches("[0-9]{1,64}") || id.matches("0+")
                || !(PREFIX + id).equals(effects.path(0).path("tid").textValue())) {
            return CommandPayload.Empty.INSTANCE;
        }
        return new DisplayOrder(new OrderKey(id));
    }
}
