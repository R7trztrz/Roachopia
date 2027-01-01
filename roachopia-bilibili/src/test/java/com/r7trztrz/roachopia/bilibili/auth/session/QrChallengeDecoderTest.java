package com.r7trztrz.roachopia.bilibili.auth.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;
import java.util.concurrent.CancellationException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Offline challenge fixtures. No provider data, network or files are needed.
 *
 * @author Simon Tian
 */
class QrChallengeDecoderTest {
    static final String KEY = "synthetic-fixture-key";
    static final String URL = "https://passport.bilibili.com/h5-app/passport/login/scan"
            + "?navhide=1&qrcode_key=" + KEY + "&from=fixture";
    private final UUID id = UUID.randomUUID();

    static JsonNode response(String url, String key) {
        var root = JsonNodeFactory.instance.objectNode().put("code", 0);
        root.putObject("data").put("url", url).put("qrcode_key", key);
        return root;
    }

    @Test
    void roundTripsOriginalAndExpiresAtTheExactDeadline() throws Exception {
        long start = Long.MAX_VALUE - 100;
        var challenge = QrChallengeDecoder.decode(response(URL, KEY), id, start);
        assertEquals(id, challenge.loginId);
        assertEquals(URL, QrCodeEncoderTest.decode(challenge.code(start)));
        assertFalse(challenge.toString().contains(KEY));
        long deadline = start + QrChallenge.LIFETIME.toNanos();
        assertEquals(KEY, challenge.pollingKey(deadline - 1));
        assertEquals(1, challenge.remainingNanos(deadline - 1));
        var failure = assertThrows(LoginException.class, () -> challenge.code(deadline));
        assertEquals(LoginException.Reason.QR_EXPIRED, failure.reason());
        assertThrows(CancellationException.class, () -> challenge.pollingKey(start));
    }

    @Test
    void acceptsCurrentScanTargetWithoutMixingHostAndPathPairs() throws Exception {
        String current = URL.replace("passport.bilibili.com/h5-app/passport/login/scan",
                "account.bilibili.com/h5/account-h5/auth/scan-web");
        try (var challenge = QrChallengeDecoder.decode(response(current, KEY), id, 0)) {
            assertEquals(current, QrCodeEncoderTest.decode(challenge.code(0)));
        }
        reject(response(current.replace("account.bilibili.com", "passport.bilibili.com"), KEY));
        reject(response(URL.replace("passport.bilibili.com", "account.bilibili.com"), KEY));
        reject(response(current.replace("account.bilibili.com", "account.bilibili.com.invalid"), KEY));
    }

    @Test
    void invalidationIsIdempotent() {
        var challenge = QrChallengeDecoder.decode(response(URL, KEY), id, 0);
        challenge.close();
        challenge.close();
        assertThrows(CancellationException.class, () -> challenge.code(0));
        assertThrows(CancellationException.class, () -> challenge.pollingKey(0));
    }

    private void reject(JsonNode body) {
        var error = assertThrows(LoginException.class, () -> QrChallengeDecoder.decode(body, id, 0));
        assertEquals(LoginException.Reason.PROTOCOL, error.reason());
        assertNull(error.getCause());
        assertFalse(error.toString().contains(KEY));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://passport.bilibili.com", "https://passport.bilibili.com.invalid",
            "https://user@passport.bilibili.com", "https://passport.bilibili.com:8443",
            "https://passport.bilibili.com/other", "not a uri"})
    void validatesAuthorityAndPath(String origin) {
        reject(response(URL.replace("https://passport.bilibili.com", origin), KEY));
    }

    @Test
    void rejectsMissingMismatchedAndAmbiguousValues() {
        reject(JsonNodeFactory.instance.objectNode());
        reject(response(null, KEY));
        reject(response(URL, null));
        reject(response(URL, "short"));
        reject(response(URL, "x".repeat(257)));
        reject(response(URL, KEY + "x"));
        reject(response(URL.replace("qrcode_key", "other"), KEY));
        reject(response(URL + "&qrcode_key=" + KEY, KEY));
        reject(response(URL + "&%71rcode_key=other", KEY));
        reject(response(URL + "#fragment", KEY));
        reject(response(URL + "x".repeat(2048), KEY));
    }
}
