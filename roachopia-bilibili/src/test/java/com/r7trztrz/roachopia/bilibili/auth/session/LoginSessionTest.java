package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.LoginIdentity;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.CancellationException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Credentials move exactly once and remain usable only by the new owner.
 *
 * @author Simon Tian
 */
class LoginSessionTest {
    @Test void credentialsAreTransferredWithoutCopying() {
        var attempt = new LoginAttempt(null);
        var original = attempt.credentials;
        var account = new LoginIdentity("42", Optional.empty(), Optional.empty(), Optional.empty());
        try (var session = attempt.transfer(account)) {
            assertSame(original, session.credentials);
            assertEquals(attempt.id, session.id);
            assertNull(attempt.credentials);
            attempt.release();
            assertFalse(session.credentials.hasSession());
            assertThrows(IllegalStateException.class, () -> attempt.transfer(account));
        }
        assertThrows(CancellationException.class, original::hasSession);
    }
}
