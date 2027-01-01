package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.account.AccountDecoder;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginIdentity;
import com.r7trztrz.roachopia.core.live.auth.SessionValidationResult;

import java.time.Duration;

import static com.r7trztrz.roachopia.core.live.auth.SessionValidationResult.*;

/**
 * Verify both the pre-request and returned account hints, including cookie deletion or rotation.
 *
 * @author Simon Tian
 */
final class AccountVerifier {
    private final LoginHttpClient http;

    AccountVerifier(LoginHttpClient http) {
        this.http = http;
    }

    /** A denial alone is not evidence of logout. Always compare with the originally verified UID. */
    SessionMonitor.Reply revalidate(LoginCredentials credentials, String uid, Duration remaining)
            throws InterruptedException {
        if (!credentials.hasSession()) return SessionMonitor.Reply.failure(CREDENTIALS_MISSING);
        try {
            var root = http.get(LoginEndpoint.ACCOUNT, credentials, remaining);
            if (!credentials.hasSession()) return SessionMonitor.Reply.failure(CREDENTIALS_MISSING);
            var data = root.path("data");
            var login = data.path("isLogin");
            if (login.isBoolean() && !login.booleanValue()) return SessionMonitor.Reply.failure(SIGNED_OUT);
            var account = AccountDecoder.decode(root);
            if (!uid.equals(account.userId())) return SessionMonitor.Reply.failure(IDENTITY_MISMATCH);
            credentials.checkIdentity(uid);
            return SessionMonitor.Reply.success(account);
        } catch (BilibiliApiException error) {
            if (!credentials.hasSession()) return SessionMonitor.Reply.failure(CREDENTIALS_MISSING);
            return SessionMonitor.Reply.failure(classify(error));
        } catch (LoginException error) {
            return SessionMonitor.Reply.failure(error.reason() == LoginException.Reason.IDENTITY_MISMATCH
                    ? IDENTITY_MISMATCH : PROTOCOL);
        }
    }

    static SessionValidationResult classify(BilibiliApiException error) {
        if (error.platformCode().orElse(0) == -101) return SIGNED_OUT;
        return switch (error.reason()) {
            case NETWORK -> NETWORK;
            case TIMEOUT -> TIMEOUT;
            case RATE_LIMITED -> RATE_LIMITED;
            case ACCESS_DENIED -> ACCESS_DENIED;
            default -> PROTOCOL;
        };
    }

    LoginIdentity verify(LoginCredentials credentials, Duration remaining) throws InterruptedException {
        if (!credentials.hasSession()) throw new LoginException(LoginException.Reason.ACCESS_DENIED);
        try {
            var profile = AccountDecoder.decode(http.get(LoginEndpoint.ACCOUNT, credentials, remaining));
            if (!credentials.hasSession()) throw new LoginException(LoginException.Reason.ACCESS_DENIED);
            credentials.checkIdentity(profile.userId());
            return profile;
        } catch (BilibiliApiException error) {
            throw QrLoginApi.failure(error);
        }
    }
}
