package com.r7trztrz.roachopia.bilibili.http;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the common response envelope independently of the HTTP transport.
 *
 * @author Simon Tian
 */
class BilibiliApiResponseTest {
    @Test
    void retainsEndpointFieldsOnSuccess() throws Exception {
        var root = BilibiliApiResponse.parse("{\"code\":0,\"data\":{\"room_id\":42},\"extra\":true}".getBytes(UTF_8));
        assertEquals(42, root.path("data").path("room_id").intValue());
        assertTrue(root.path("extra").booleanValue());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{}", "{", "{\"code\":false}", "{\"code\":\"0\"}",
            "{\"code\":0.5}", "{\"code\":4294967296}", "{\"code\":0,\"code\":1}", "{\"code\":0}{}"})
    void rejectsAmbiguousOrMalformedResponses(String body) {
        var error = assertThrows(BilibiliApiException.class, () -> BilibiliApiResponse.parse(body.getBytes(UTF_8)));
        assertEquals(PROTOCOL, error.reason());
        assertEquals(200, error.httpStatus().orElseThrow());
        assertTrue(error.platformCode().isEmpty());
        assertNull(error.getCause());
    }

    @Test
    void keepsBusinessCodeWithoutDisclosingProviderText() {
        var body = "{\"code\":-352,\"message\":\"private-data\"}".getBytes(UTF_8);
        var error = assertThrows(BilibiliApiException.class, () -> BilibiliApiResponse.parse(body));
        assertEquals(ACCESS_DENIED, error.reason());
        assertEquals(200, error.httpStatus().orElseThrow());
        assertEquals(-352, error.platformCode().orElseThrow());
        assertFalse(error.toString().contains("private-data"));
        assertNull(error.getCause());
    }
}
