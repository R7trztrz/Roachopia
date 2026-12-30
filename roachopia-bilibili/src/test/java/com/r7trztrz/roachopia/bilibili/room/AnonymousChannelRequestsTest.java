package com.r7trztrz.roachopia.bilibili.room;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies guest request boundaries without contacting a live server.
 *
 * @author Simon Tian
 */
class AnonymousChannelRequestsTest {
    @Test
    void preparesCredentialFreeRequestForCanonicalRoom() throws Exception {
        var nav = new JsonMapper().readTree("""
                {"code":-101,"data":{"wbi_img":{
                  "img_url":"https://i0.hdslb.com/bfs/wbi/0123456789abcdef0123456789abcdef.png",
                  "sub_url":"https://i0.hdslb.com/bfs/wbi/abcdef0123456789abcdef0123456789.png"}}}
                """);
        var request = AnonymousChannelRequests.prepare(42, nav, Instant.ofEpochSecond(123));
        assertEquals("https", request.uri().getScheme());
        assertEquals("api.live.bilibili.com", request.uri().getHost());
        var query = Wbi.parseQuery(request.uri().getRawQuery());
        assertEquals("42", query.get("id"));
        assertEquals("0", query.get("type"));
        assertEquals("123", query.get("wts"));
        assertFalse(query.get("w_rid").isBlank());
        assertTrue(request.headers().firstValue("Cookie").isEmpty());
        assertTrue(request.headers().firstValue("Authorization").isEmpty());
    }

    @Test
    void rejectsMissingMetadata() {
        assertThrows(BilibiliApiException.class,
                () -> AnonymousChannelRequests.prepare(42, new JsonMapper().createObjectNode(), Instant.EPOCH));
    }

    @Test
    void exhaustedBudgetPreventsNavigation() {
        var requests = new AnonymousChannelRequests(new BilibiliHttpClient());
        assertThrows(BilibiliApiException.class, () -> requests.create(42, () -> Duration.ZERO));
    }
}
