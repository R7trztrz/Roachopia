package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.interaction.event.BlindBoxInfo;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Strict JSON amounts with lenient, optional display metadata.
 *
 * @author Simon Tian
 */
final class GiftV1Decoder {
    private GiftV1Decoder() {}

    static GiftBatch decode(JsonNode data) {
        long uid = positive(data.path("uid"));
        var user = uid > 0 ? LiveUser.identified("uid:" + uid, data.path("uname").textValue())
                : LiveUser.anonymous();
        long seconds = positive(data.path("timestamp"));
        var timestamp = seconds >= 1_000_000_000 && seconds < 253_402_300_800L
                ? Optional.of(Instant.ofEpochSecond(seconds)) : Optional.<Instant>empty();
        var blind = box(data.path("blind_gift"));
        try {
            var tid = data.path("tid");
            String transaction = tid.isTextual() ? tid.textValue() : Long.toString(positive(tid));
            var item = new GiftItem(0, positive(data.path("giftId")), data.path("giftName").textValue(),
                    positive(data.path("num")), amount(data.path("price")), amount(data.path("total_coin")),
                    data.path("coin_type").textValue(), Optional.of(transaction));
            return new GiftBatch(user, timestamp, blind, List.of(item), 0);
        } catch (IllegalArgumentException invalid) {
            return new GiftBatch(user, timestamp, blind, List.of(), 1);
        }
    }

    private static Optional<BlindBoxInfo> box(JsonNode node) {
        if (node.isMissingNode() || node.isNull()) return Optional.empty();
        var id = node.path("original_gift_id");
        String rawId = id.isTextual() ? id.textValue() : Long.toString(positive(id));
        var price = node.path("original_gift_price");
        var unit = price.isIntegralNumber() && price.canConvertToLong() && price.longValue() >= 0
                ? OptionalLong.of(price.longValue()) : OptionalLong.empty();
        return Optional.of(new BlindBoxInfo(Optional.of(rawId),
                Optional.ofNullable(node.path("original_gift_name").textValue()), unit));
    }

    private static long positive(JsonNode node) {
        return node.isIntegralNumber() && node.canConvertToLong() && node.longValue() > 0 ? node.longValue() : 0;
    }

    private static OptionalLong amount(JsonNode node) {
        if (node.isMissingNode() || node.isNull()) return OptionalLong.empty();
        if (!node.isIntegralNumber() || !node.canConvertToLong()) {
            throw new IllegalArgumentException("Expected integer amount");
        }
        return OptionalLong.of(node.longValue());
    }
}
