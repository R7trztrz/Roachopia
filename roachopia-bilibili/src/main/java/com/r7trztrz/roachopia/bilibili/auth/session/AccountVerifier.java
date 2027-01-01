package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.account.AccountDecoder;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginIdentity;

import java.time.Duration;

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
