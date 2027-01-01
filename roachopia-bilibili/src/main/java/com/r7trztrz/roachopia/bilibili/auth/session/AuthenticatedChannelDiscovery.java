package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.bilibili.room.AnonymousChannelRequests;
import com.r7trztrz.roachopia.bilibili.room.ChannelDiscovery;
import com.r7trztrz.roachopia.bilibili.room.ChannelInfo;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;

import java.time.Duration;
import java.util.function.Supplier;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.LOGIN_EXPIRED;

/**
 * Use public navigation and a fresh account-bound channel request for every attempt.
 *
 * @author Simon Tian
 */
final class AuthenticatedChannelDiscovery {
    private final ChannelDiscovery.RequestFactory requests;
    private final LoginHttpClient.Transport transport;

    AuthenticatedChannelDiscovery(BilibiliHttpClient http) {
        this(new AnonymousChannelRequests(http), http::loginGet);
    }

    AuthenticatedChannelDiscovery(ChannelDiscovery.RequestFactory requests, LoginHttpClient.Transport transport) {
        this.requests = requests;
        this.transport = transport;
    }

    ChannelInfo resolve(LoginCredentials credentials, String uid, long roomId, Supplier<Duration> remaining)
            throws BilibiliApiException, InterruptedException {
        var prepared = requests.create(roomId, remaining);
        var request = credentials.beginChannel(prepared, uid);
        try {
            var left = remaining.get();
            var timeout = left.compareTo(BilibiliHttpClient.REQUEST_TIMEOUT) < 0
                    ? left : BilibiliHttpClient.REQUEST_TIMEOUT;
            var response = transport.get(request, timeout,
                    (headers, ok) -> credentials.receive(LoginEndpoint.CHANNEL, headers, ok));
            credentials.checkIdentity(uid);
            if (!credentials.hasSession()) throw new LiveConnectionException(LOGIN_EXPIRED);
            return ChannelDiscovery.parse(roomId, response.path("data"));
        } catch (BilibiliApiException failure) {
            if (failure.platformCode().orElse(0) == -101 || !credentials.hasSession()) {
                throw new LiveConnectionException(LOGIN_EXPIRED);
            }
            throw failure;
        } finally {
            credentials.finishChannel();
        }
    }
}
