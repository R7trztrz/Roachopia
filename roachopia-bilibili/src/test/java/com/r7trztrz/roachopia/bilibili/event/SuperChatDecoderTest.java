package com.r7trztrz.roachopia.bilibili.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks money, identity and privacy independently of session state.
 *
 * @author Simon Tian
 */
class SuperChatDecoderTest {
    private final ObjectMapper json = new ObjectMapper();

    @ParameterizedTest
    @ValueSource(strings = {"null", "0", "-1", "30.5", "\"30\"", "true", "9223372036854775808"})
    void rejectsInvalidPrices(String price) throws Exception {
        var data = json.readTree("{\"id\":77,\"price\":" + price + "}");
        assertSame(CommandPayload.Empty.INSTANCE, SuperChatDecoder.decode("SUPER_CHAT_MESSAGE", data));
    }

    @Test
    void normalizesIdentityAndProtectsText() throws Exception {
        var data = json.readTree("""
                {"id":"77","price":30,"uid":52,"start_time":1700000000,"message":" private ",
                 "user_info":{"uname":"viewer"}}
                """);
        var sc = assertInstanceOf(SuperChatPayload.class, SuperChatDecoder.decode("SUPER_CHAT_MESSAGE_JPN", data));
        assertEquals("77", sc.id().orElseThrow());
        assertEquals(30, sc.yuan());
        assertEquals(1700000000, sc.occurredAt().orElseThrow().getEpochSecond());
        assertEquals("uid:52", sc.user().id().orElseThrow());
        assertEquals(" private ", sc.info().message().orElseThrow());
        assertFalse(sc.toString().contains("private"));
        assertSame(CommandPayload.Empty.INSTANCE, SuperChatDecoder.decode("SUPER_CHAT_MESSAGE_DELETE", data));
    }
}
