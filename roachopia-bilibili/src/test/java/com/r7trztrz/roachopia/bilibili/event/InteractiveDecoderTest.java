package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.r7trztrz.roachopia.bilibili.event.DisplayOrder.Status.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies display references and payable evidence independently.
 *
 * @author Simon Tian
 */
class InteractiveDecoderTest {
    private final ObjectMapper json = new ObjectMapper();

    private ObjectNode sample() throws Exception {
        return (ObjectNode) json.readTree("""
                {"send_id":"interactive_pay:9001","sender_uinfo":{"uid":77},
                 "revenue_display_effect":[{"tid":"interactive_pay:9001",
                  "danmaku":{"gift_num":1,"combo_num":1,"total_num":1},
                  "combo_bar":{"combo_id":"9001","gift_id":42,"gift_name":"private",
                  "price":100,"real_single_price":100,"total_coin":100,
                  "is_blind_gift":0,"batch":0,"count":1,"gift_num":1}}]}
                """);
    }

    @Test
    void acceptsOnlyOneConsistentPaymentAndRetainsAnonymousSenders() throws Exception {
        var data = sample();
        var result = InteractiveDecoder.decode(data);
        assertEquals(SINGLE, result.status());
        assertEquals("9001", result.key().orElseThrow().orderId());
        assertEquals(100, result.item().orElseThrow().value());
        assertFalse(result.item().orElseThrow().user().isAnonymous());
        assertFalse(result.toString().contains("private"));
        assertFalse(result.toString().contains("9001"));
        data.remove("sender_uinfo");
        data.put("send_id", 9001);
        assertTrue(InteractiveDecoder.decode(data).item().orElseThrow().user().isAnonymous());
    }

    @ParameterizedTest
    @CsvSource({"price,101,AMOUNT_CONFLICT", "real_single_price,99,AMOUNT_CONFLICT", "total_coin,0,INVALID",
            "batch,1,BATCH", "count,2,COMBO", "gift_num,2,COMBO", "is_blind_gift,1,BLIND",
            "gift_id,0,INVALID", "combo_id,9002,IDENTITY_CONFLICT"})
    void mismatchesAreNeverPayable(String field, long value, DisplayOrder.Status status) throws Exception {
        var data = sample();
        ((ObjectNode) data.at("/revenue_display_effect/0/combo_bar")).put(field, value);
        var result = InteractiveDecoder.decode(data);
        assertEquals(status, result.status());
        assertTrue(result.item().isEmpty());
    }

    @Test
    void rejectsMalformedAmountsAndConflictingTransactionIds() throws Exception {
        var data = sample();
        var bar = (ObjectNode) data.at("/revenue_display_effect/0/combo_bar");
        bar.put("price", "100");
        assertEquals(INVALID, InteractiveDecoder.decode(data).status());
        bar.put("price", 100).put("gift_name", " ");
        assertEquals(INVALID, InteractiveDecoder.decode(data).status());
        bar.put("gift_name", "item").put("coin_type", "silver");
        assertEquals(INVALID, InteractiveDecoder.decode(data).status());
        ((ObjectNode) data.at("/revenue_display_effect/0")).put("tid", "interactive_pay:9002");
        assertEquals(IDENTITY_CONFLICT, InteractiveDecoder.decode(data).status());
    }

    @Test
    void requiresEveryFieldAndRejectsAggregatedEffects() throws Exception {
        var data = sample();
        var effects = data.withArray("revenue_display_effect");
        for (String key : new String[]{"combo_bar", "danmaku"}) {
            var fields = (ObjectNode) effects.get(0).path(key);
            var names = new java.util.ArrayList<String>();
            fields.fieldNames().forEachRemaining(names::add);
            for (String field : names) {
                var saved = fields.remove(field);
                assertTrue(InteractiveDecoder.decode(data).item().isEmpty(), field);
                fields.set(field, saved);
            }
        }
        effects.add(effects.get(0).deepCopy());
        assertEquals(MULTIPLE, InteractiveDecoder.decode(data).status());
        effects.remove(1);
        data.put("send_id", "9002");
        assertEquals(IDENTITY_CONFLICT, InteractiveDecoder.decode(data).status());
        data.remove("send_id");
        assertEquals(MISSING_ID, InteractiveDecoder.decode(data).status());
    }
}
