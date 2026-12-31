package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.bilibili.event.reconciliation.OrderKey;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;

import java.util.Optional;

import static com.r7trztrz.roachopia.bilibili.event.DisplayOrder.Status.*;

/**
 * Strict single-payment classification on the worker. No amount is inferred from display progress.
 *
 * @author Simon Tian
 */
final class InteractiveDecoder {
    private static final String PREFIX = "interactive_pay:";

    private InteractiveDecoder() {}

    static DisplayOrder decode(JsonNode data) {
        var effects = data.path("revenue_display_effect");
        if (!effects.isArray() || effects.isEmpty()) return reject(null, INVALID);
        if (effects.size() != 1) return reject(null, MULTIPLE);
        var effect = effects.path(0);
        var send = data.path("send_id");
        if (!send.isTextual() && !send.isIntegralNumber()) return reject(null, MISSING_ID);
        String raw = send.asText();
        String id = raw.startsWith(PREFIX) ? raw.substring(PREFIX.length()) : raw;
        String tid = effect.path("tid").textValue();
        if (!id.matches("[0-9]{1,64}") || id.matches("0+") || tid == null || tid.isBlank()) {
            return reject(null, MISSING_ID);
        }
        if (!(PREFIX + id).equals(tid)) return reject(null, IDENTITY_CONFLICT);

        // A two-field match is enough to recognize existing guard displays only.
        var key = new OrderKey(id);
        var bar = effect.path("combo_bar");
        var chat = effect.path("danmaku");
        var comboId = bar.path("combo_id");
        if ((!comboId.isTextual() && !comboId.isIntegralNumber()) || comboId.asText().isBlank()) {
            return reject(key, MISSING_ID);
        }
        if (!id.equals(comboId.asText())) return reject(null, IDENTITY_CONFLICT);
        long blind = number(bar, "is_blind_gift");
        long batch = number(bar, "batch");
        if (blind > 0) return reject(key, BLIND);
        if (batch > 0) return reject(key, BATCH);
        if (blind != 0 || batch != 0) return reject(key, INVALID);
        long[] counts = {number(bar, "count"), number(bar, "gift_num"), number(chat, "gift_num"),
                number(chat, "combo_num"), number(chat, "total_num")};
        for (long count : counts) {
            if (count < 1) return reject(key, INVALID);
            if (count > 1) return reject(key, COMBO);
        }

        long giftId = number(bar, "gift_id");
        String name = bar.path("gift_name").textValue();
        long price = number(bar, "price");
        long total = number(bar, "total_coin");
        long single = number(bar, "real_single_price");
        if (giftId <= 0 || name == null || name.isBlank() || price <= 0 || total <= 0 || single <= 0
                || (bar.has("coin_type") && !"gold".equals(bar.path("coin_type").textValue()))) {
            return reject(key, INVALID);
        }
        if (price != total || price != single) return reject(key, AMOUNT_CONFLICT);
        var sender = data.path("sender_uinfo");
        long uid = number(sender, "uid");
        var user = uid > 0 ? LiveUser.identified("uid:" + uid, sender.path("base").path("name").textValue())
                : LiveUser.anonymous();
        return new DisplayOrder(Optional.of(key), SINGLE, Optional.of(new DisplayOrder.Item(giftId, name, price, user)));
    }

    private static long number(JsonNode object, String field) {
        var node = object.path(field);
        return node.isIntegralNumber() && node.canConvertToLong() ? node.longValue() : -1;
    }

    private static DisplayOrder reject(OrderKey reference, DisplayOrder.Status reason) {
        return new DisplayOrder(Optional.ofNullable(reference), reason, Optional.empty());
    }
}
