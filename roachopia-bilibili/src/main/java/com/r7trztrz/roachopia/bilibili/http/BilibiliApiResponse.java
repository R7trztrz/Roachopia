package com.r7trztrz.roachopia.bilibili.http;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.io.IOException;

/**
 * Strict platform envelope validation. Only an explicit guest lookup may be logged out.
 *
 * @author Simon Tian
 */
final class BilibiliApiResponse {
    private BilibiliApiResponse() {}

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    /** Validate the envelope only. Different endpoints have different data shapes. */
    static JsonNode parse(byte[] body) throws BilibiliApiException {
        return parse(body, false);
    }

    static JsonNode parse(byte[] body, boolean guestNavigation) throws BilibiliApiException {
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (IOException invalid) {
            throw BilibiliApiException.response(200, Reason.PROTOCOL);
        }
        JsonNode code = root.path("code");
        if (!code.isIntegralNumber() || !code.canConvertToInt()) {
            throw BilibiliApiException.response(200, Reason.PROTOCOL);
        }
        // Anonymous navigation may return public metadata alongside the logged-out status.
        boolean loggedOutGuest = guestNavigation && code.intValue() == -101;
        if (code.intValue() != 0 && !loggedOutGuest) {
            throw BilibiliApiException.platform(code.intValue());
        }
        return root;
    }
}
