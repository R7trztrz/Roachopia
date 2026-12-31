package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the distinction between absence and invalid monetary data.
 *
 * @author Simon Tian
 */
class GiftV1DecoderTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void preservesIdentityAndMissingPriceWithoutLeakingNames() throws Exception {
        var batch = GiftV1Decoder.decode(json.readTree("""
                {"uid":42,"timestamp":1700000000,"num":2,"tid":"secret","total_coin":20,"blind_gift":null}
                """));
        var item = batch.items().get(0);
        assertFalse(batch.user().isAnonymous());
        assertEquals(1700000000, batch.occurredAt().orElseThrow().getEpochSecond());
        assertFalse(batch.blind());
        assertTrue(item.price().isEmpty());
        assertEquals(20, item.total().getAsLong());
        assertEquals("secret", item.transaction().orElseThrow());
        assertFalse(item.toString().contains("secret"));
    }

    @Test
    void readsOriginalBoxIndependentlyOfReward() throws Exception {
        var batch = GiftV1Decoder.decode(json.readTree("""
                {"num":1,"giftId":12,"blind_gift":{"original_gift_id":9,
                "original_gift_name":"Box","original_gift_price":5000}}
                """));
        var box = batch.blindBox().orElseThrow();
        assertEquals("9", box.giftId().orElseThrow());
        assertEquals("Box", box.giftName().orElseThrow());
        assertEquals(5000, box.unitPrice().orElseThrow());
        assertEquals(12, batch.items().get(0).id());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1.5", "true", "\"100\"", "9223372036854775808"})
    void rejectsInvalidPricesEvenWithTotal(String price) throws Exception {
        var data = json.readTree("{\"num\":1,\"total_coin\":100,\"price\":" + price + "}");
        assertEquals(1, GiftV1Decoder.decode(data).invalidItems());
    }
}
