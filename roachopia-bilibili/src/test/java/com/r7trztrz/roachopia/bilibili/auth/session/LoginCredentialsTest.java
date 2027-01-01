package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.LoginException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.stream.IntStream;

import static com.r7trztrz.roachopia.bilibili.auth.session.LoginEndpoint.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Synthetic cookies only. Inspect requests inside the adapter without exposing a credential getter.
 *
 * @author Simon Tian
 */
class LoginCredentialsTest {
    private final LoginCredentials credentials = new LoginCredentials(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    private static final String DOMAIN = "; Domain=.bilibili.com; Path=/; Secure; HttpOnly";

    private String header(LoginEndpoint target) {
        return credentials.request(target, target == POLL ? "fixture" : null)
                .headers().firstValue("Cookie").orElse("");
    }

    @Test
    void restrictsDestinationsAndKeepsEncoding() {
        credentials.receive(POLL, List.of("SESSDATA=test%2Btoken==" + DOMAIN, "ignored=private",
                "buvid3=device" + DOMAIN, "sid=host; Path=/", "bili_jct=only; Domain=bilibili.com; Path=/x/web"), true);
        assertTrue(credentials.hasSession());
        assertEquals("SESSDATA=test%2Btoken==; buvid3=device", header(ACCOUNT));
        assertEquals("buvid3=device", header(GENERATE));
        assertEquals("buvid3=device", header(POLL));
        assertTrue(header(DEVICE).isEmpty());
        assertFalse(credentials.toString().contains("token"));
    }

    @Test
    void hostOnlyAndPathBoundariesAreEnforced() {
        credentials.receive(ACCOUNT, List.of("sid=root; Path=/", "sid=specific; Path=/x",
                "buvid3=device; Path=/", "SESSDATA=wrong; Path=/x/web-interface/na"), true);
        assertEquals("sid=specific; sid=root; buvid3=device", header(ACCOUNT));
        assertTrue(header(GENERATE).isEmpty());
        assertFalse(credentials.hasSession());
    }

    @Test
    void honorsDeletionAndMaxAgePrecedenceEvenOnFailure() {
        credentials.receive(POLL, List.of("SESSDATA=test" + DOMAIN
                + "; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Max-Age=10"), true);
        assertTrue(credentials.hasSession());
        credentials.receive(ACCOUNT, List.of("SESSDATA=gone" + DOMAIN + "; Max-Age=0", "sid=bad" + DOMAIN), false);
        assertTrue(header(ACCOUNT).isEmpty());
        credentials.receive(POLL, List.of("SESSDATA=test" + DOMAIN), true);
        credentials.receive(POLL, List.of("SESSDATA=gone" + DOMAIN + "; Expires=Thu, 01-Jan-1970 00:00:00 GMT"), true);
        assertFalse(credentials.hasSession());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Domain=evilbilibili.com", "Domain=com", "Domain=api.bilibili.com",
            "Domain=bilibili.com; Domain=com", "Path=relative", "Max-Age=x", "Expires=invalid"})
    void rejectsInvalidScopesWithoutPartialUpdates(String field) {
        var failure = assertThrows(LoginException.class, () -> credentials.receive(POLL,
                List.of("sid=first" + DOMAIN, "SESSDATA=private; " + field), true));
        assertEquals(LoginException.Reason.PROTOCOL, failure.reason());
        assertTrue(header(ACCOUNT).isEmpty());
        assertFalse(failure.toString().contains("private"));
    }

    @Test
    void rejectsHeaderInjectionAndOversizeBatches() {
        assertThrows(LoginException.class, () -> credentials.receive(POLL, List.of("sid=x\r\nInjected: yes"), true));
        assertThrows(LoginException.class, () -> credentials.receive(POLL, List.of("sid=" + "x".repeat(4093)), true));
        assertThrows(LoginException.class, () -> credentials.receive(ACCOUNT,
                IntStream.range(0, 33).mapToObj(i -> "sid=x; Path=/p" + i).toList(), true));
        assertThrows(LoginException.class, () -> credentials.receive(ACCOUNT,
                IntStream.range(0, 9).mapToObj(i -> "sid=" + "x".repeat(4000) + "; Path=/p" + i).toList(), true));
        assertTrue(header(ACCOUNT).isEmpty());
    }

    @Test
    void limitsAreInclusiveAndReplacementDoesNotConsumeAnotherSlot() {
        credentials.receive(ACCOUNT, List.of("sid=" + "x".repeat(4092)), true);
        credentials.receive(ACCOUNT, List.of("sid=new"), true);
        assertEquals("sid=new", header(ACCOUNT));
        credentials.receive(ACCOUNT, IntStream.range(0, 31).mapToObj(i -> "sid=x; Path=/p" + i).toList(), true);
        assertThrows(LoginException.class, () -> credentials.receive(ACCOUNT, List.of("sid=x; Path=/extra"), true));
        credentials.receive(ACCOUNT, List.of("sid=updated"), true);
        assertEquals("sid=updated", header(ACCOUNT));
    }

    @Test
    void onlyTheRightOriginCanInstallSessionCredentials() {
        credentials.receive(GENERATE, List.of("SESSDATA=test" + DOMAIN), true);
        credentials.receive(DEVICE, List.of("SESSDATA=test" + DOMAIN), true);
        assertFalse(credentials.hasSession());
        credentials.receive(POLL, List.of("SESSDATA=test; Path=/"), true);
        assertFalse(credentials.hasSession());
        credentials.receive(POLL, List.of("SESSDATA=test" + DOMAIN), true);
        assertTrue(credentials.hasSession());
    }

    @Test
    void conflictingIdentityHintsCannotOverwriteEachOtherInOneBatch() {
        var failure = assertThrows(LoginException.class, () -> credentials.receive(POLL,
                List.of("DedeUserID=42" + DOMAIN, "DedeUserID=43" + DOMAIN), true));
        assertEquals(LoginException.Reason.IDENTITY_MISMATCH, failure.reason());
        assertTrue(header(ACCOUNT).isEmpty());
    }

    @Test
    void closeIsFinalAndIdempotent() {
        credentials.receive(POLL, List.of("SESSDATA=fake" + DOMAIN), true);
        credentials.close();
        credentials.close();
        assertThrows(CancellationException.class, () -> header(ACCOUNT));
        assertThrows(CancellationException.class, () -> credentials.receive(POLL, List.of(), true));
    }
}
