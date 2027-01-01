package com.r7trztrz.roachopia.bilibili.auth.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.http.BilibiliHttpClient;
import com.r7trztrz.roachopia.core.live.auth.LoginException;

import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CancellationException;

/**
 * Single-exchange login transport for the login worker. Only the coordinator may retry.
 * Keep sanitized platform codes internal so identity verification can distinguish logout
 * from an ordinary access refusal. Neither raw requests nor response headers are returned.
 *
 * @author Simon Tian
 */
final class LoginHttpClient {
    /**
     * Internal test seam for loopback traffic. Production always owns a separate client.
     *
     * @author Simon Tian
     */
    @FunctionalInterface
    interface Transport {
        JsonNode get(HttpRequest request, Duration timeout, BilibiliHttpClient.CookieSink sink)
                throws BilibiliApiException, InterruptedException;
    }

    private final Transport transport;
    private long successful, timeouts, network, protocol, limited, denied, cancelled;

    synchronized LoginHttpDiagnostics diagnostics() {
        long total = successful + timeouts + network + protocol + limited + denied + cancelled;
        return new LoginHttpDiagnostics(total, successful, timeouts, network, protocol, limited, denied, cancelled);
    }

    private synchronized void failed(BilibiliApiException error) {
        switch (error.reason()) {
            case TIMEOUT -> timeouts++;
            case NETWORK -> network++;
            case RATE_LIMITED -> limited++;
            case ACCESS_DENIED -> denied++;
            default -> protocol++;
        }
    }

    LoginHttpClient() {
        this(new BilibiliHttpClient()::loginGet);
    }

    LoginHttpClient(Transport transport) {
        this.transport = Objects.requireNonNull(transport);
    }

    JsonNode get(LoginEndpoint endpoint, LoginCredentials credentials)
            throws BilibiliApiException, InterruptedException {
        return get(endpoint, credentials, BilibiliHttpClient.REQUEST_TIMEOUT);
    }

    JsonNode get(LoginEndpoint endpoint, LoginCredentials credentials, Duration remaining)
            throws BilibiliApiException, InterruptedException {
        var timeout = remaining.compareTo(BilibiliHttpClient.REQUEST_TIMEOUT) < 0
                ? remaining : BilibiliHttpClient.REQUEST_TIMEOUT;
        return exchange(endpoint, credentials, null, timeout);
    }

    JsonNode poll(String key, LoginCredentials credentials)
            throws BilibiliApiException, InterruptedException {
        return exchange(LoginEndpoint.POLL, credentials, key, BilibiliHttpClient.REQUEST_TIMEOUT);
    }

    private JsonNode exchange(LoginEndpoint endpoint, LoginCredentials credentials, String key, Duration timeout)
            throws BilibiliApiException, InterruptedException {
        try {
            var result = execute(endpoint, credentials, key, timeout);
            synchronized (this) { successful++; }
            return result;
        } catch (InterruptedException | CancellationException stopped) {
            synchronized (this) { cancelled++; }
            throw stopped;
        } catch (BilibiliApiException failure) {
            failed(failure);
            throw failure;
        } catch (LoginException invalid) {
            synchronized (this) {
                if (invalid.reason() == LoginException.Reason.IDENTITY_MISMATCH) denied++;
                else protocol++;
            }
            throw invalid;
        }
    }

    private JsonNode execute(LoginEndpoint endpoint, LoginCredentials credentials, String key, Duration timeout)
            throws BilibiliApiException, InterruptedException {
        credentials.begin();
        try {
            var request = credentials.request(endpoint, key);
            return transport.get(request, timeout,
                    (headers, successful) -> credentials.receive(endpoint, headers, successful));
        } finally {
            // Close wins even if the HTTP implementation returned a late result without headers.
            credentials.finish();
        }
    }
}
