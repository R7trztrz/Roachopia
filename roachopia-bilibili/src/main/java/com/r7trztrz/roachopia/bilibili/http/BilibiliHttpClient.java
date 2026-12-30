package com.r7trztrz.roachopia.bilibili.http;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Reusable blocking JSON transport for the adapter's background task. The caller
 * owns retry policy, endpoint selection and the overall initialization deadline.
 *
 * @author Simon Tian
 */
public final class BilibiliHttpClient {
    static final URI GUEST_NAVIGATION = URI.create("https://api.bilibili.com/x/web-interface/nav");
    static final int MAX_RESPONSE_BYTES = 1024 * 1024;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(12);
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private final HttpClient client;

    public BilibiliHttpClient() {
        client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /**
     * Execute a GET prepared by a trusted adapter. A shorter request timeout
     * can be supplied for the remaining session budget. Interrupt to cancel.
     */
    public JsonNode get(HttpRequest request) throws BilibiliApiException, InterruptedException {
        return get(request, REQUEST_TIMEOUT);
    }

    /** Bound a single exchange by both its own timeout and the caller's remaining time. */
    public JsonNode get(HttpRequest request, Duration remaining) throws BilibiliApiException, InterruptedException {
        Objects.requireNonNull(request, "request");
        if (remaining.isZero() || remaining.isNegative()) {
            throw BilibiliApiException.transport(Reason.TIMEOUT);
        }
        if (!request.method().equals("GET") || request.bodyPublisher().isPresent()) {
            throw new IllegalArgumentException("Expected a GET request without a body");
        }
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        Duration timeout = request.timeout().filter(t -> t.compareTo(REQUEST_TIMEOUT) < 0)
                .orElse(REQUEST_TIMEOUT);
        if (remaining.compareTo(timeout) < 0) {
            timeout = remaining;
        }
        var pending = client.sendAsync(request, LimitedBodySubscriber::new);
        try {
            // Bound the complete response, including stalls after the headers have arrived.
            var response = pending.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            return parse(response.body(), request.uri());
        } catch (InterruptedException cancelled) {
            pending.cancel(true);
            throw cancelled;
        } catch (TimeoutException expired) {
            pending.cancel(true);
            throw BilibiliApiException.transport(Reason.TIMEOUT);
        } catch (ExecutionException failed) {
            for (Throwable cause = failed.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof BilibiliApiException api) {
                    throw api;
                }
                if (cause instanceof HttpTimeoutException) {
                    throw BilibiliApiException.transport(Reason.TIMEOUT);
                }
            }
            throw BilibiliApiException.transport(Reason.NETWORK);
        }
    }

    /** Fetch public navigation metadata without account credentials. */
    public JsonNode guestNavigation(Duration remaining) throws BilibiliApiException, InterruptedException {
        return get(HttpRequest.newBuilder(GUEST_NAVIGATION).GET().build(), remaining);
    }

    /** Validate the envelope only. Different endpoints have different data shapes. */
    static JsonNode parse(byte[] body) throws BilibiliApiException {
        return parse(body, null);
    }

    static JsonNode parse(byte[] body, URI endpoint) throws BilibiliApiException {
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
        boolean loggedOutGuest = GUEST_NAVIGATION.equals(endpoint) && code.intValue() == -101;
        if (code.intValue() != 0 && !loggedOutGuest) {
            throw BilibiliApiException.platform(code.intValue());
        }
        return root;
    }
}
