package com.r7trztrz.roachopia.bilibili.room;

import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks WBI against a published vector and validates anonymous navigation responses without contacting Bilibili.
 *
 * @author Simon Tian
 */
class WbiTest {
    private static final String IMG_KEY = "7cd084941338484aae1ad9425b84077c";
    private static final String SUB_KEY = "4932caff0ff746eab6f01bf08b70ac45";
    private static final Wbi.Keys KEYS = new Wbi.Keys(IMG_KEY, SUB_KEY);

    @Test
    void matchesPublishedWbiTestVector() {
        assertEquals("ea1db124af3c7062474693fa704f4ff8", Wbi.mixinKey(IMG_KEY, SUB_KEY));
        var signed = Wbi.sign(Map.of("foo", "114", "bar", "514", "zab", "1919810"), KEYS, 1702204169L);
        assertEquals("8f6f2b5b3d485fe1886cec6a0be8c5d4", signed.get("w_rid"));
        assertEquals("1702204169", signed.get("wts"));
        var unsigned = new TreeMap<>(signed);
        unsigned.remove("w_rid");
        assertEquals("bar=514&foo=114&wts=1702204169&zab=1919810", Wbi.query(unsigned));
        assertTrue(Wbi.query(signed).endsWith("&w_rid=8f6f2b5b3d485fe1886cec6a0be8c5d4"));
    }

    @Test
    void filtersWbiCharactersAndIgnoresStaleSignatureParameters() {
        var original = new TreeMap<String, String>();
        original.put("id", "42");
        original.put("name", "a!b'c(d)e*f");
        original.put("wts", "1");
        original.put("w_rid", "stale");
        var signed = Wbi.sign(original, KEYS, 123L);
        assertEquals("abcdef", signed.get("name"));
        assertEquals("123", signed.get("wts"));
        assertTrue(signed.get("w_rid").matches("[0-9a-f]{32}"));
        assertNotEquals("stale", signed.get("w_rid"));
        assertTrue(Wbi.query(signed).contains("name=abcdef"));
    }

    @Test
    void percentEncodesQueryLikeEncodeUriComponent() {
        var parameters = new TreeMap<String, String>();
        parameters.put("foo", "one one four");
        parameters.put("bar", "五一四");
        parameters.put("baz", "1919810");
        assertEquals("bar=%E4%BA%94%E4%B8%80%E5%9B%9B&baz=1919810&foo=one%20one%20four",
                Wbi.query(parameters));
        assertEquals(parameters, Wbi.parseQuery(Wbi.query(parameters)));
    }

    @Test
    void readsKeysFromAnonymousNavAndRejectsIncompleteReplies() throws Exception {
        var navigation = new JsonMapper().readTree("""
                {"code":-101,"message":"账号未登录","data":{"wbi_img":{
                  "img_url":"https://i0.hdslb.com/bfs/wbi/%s.png",
                  "sub_url":"https://i0.hdslb.com/bfs/wbi/%s.png"}}}
                """.formatted(IMG_KEY, SUB_KEY));
        assertEquals(KEYS, Wbi.parseNav(navigation));
        for (String invalid : List.of("{}", "{\"data\":{\"wbi_img\":{}}}",
                "{\"data\":{\"wbi_img\":{\"img_url\":\"https://i0.hdslb.com/bfs/wbi/short.png\","
                        + "\"sub_url\":\"https://i0.hdslb.com/bfs/wbi/" + SUB_KEY + ".png\"}}}")) {
            var error = assertThrows(IllegalStateException.class,
                    () -> Wbi.parseNav(new JsonMapper().readTree(invalid)));
            assertTrue(error.getMessage().contains("WBI"));
        }
    }
}
