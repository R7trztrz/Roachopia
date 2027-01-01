package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.core.live.auth.LoginException;

import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * A single QR issuance on the login worker. Polling and retries belong to the login coordinator.
 *
 * @author Simon Tian
 */
final class QrLoginApi {
    private final LoginHttpClient http;

    QrLoginApi(LoginHttpClient http) {
        this.http = http;
    }

    QrChallenge issue(UUID loginId, LoginCredentials credentials, LongSupplier clock) throws InterruptedException {
        try {
            var response = http.get(LoginEndpoint.GENERATE, credentials);
            return QrChallengeDecoder.decode(response, loginId, clock.getAsLong());
        } catch (BilibiliApiException error) {
            throw new LoginException(switch (error.reason()) {
                case NETWORK -> LoginException.Reason.NETWORK;
                case TIMEOUT -> LoginException.Reason.TIMEOUT;
                case RATE_LIMITED -> LoginException.Reason.RATE_LIMITED;
                case ACCESS_DENIED -> LoginException.Reason.ACCESS_DENIED;
                default -> LoginException.Reason.PROTOCOL;
            });
        }
    }
}
