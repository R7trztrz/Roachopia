package com.r7trztrz.roachopia.bilibili.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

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
        if (request.headers().firstValue("Cookie").isPresent()
                || request.headers().firstValue("Cookie2").isPresent()) {
            throw new IllegalArgumentException("Anonymous requests cannot carry cookies");
        }
        return exchange(request, remaining, false, (headers, successful) -> {});
    }

    /**
     * A short-lived sink for response headers. On failure honor deletions only.
     * Never publish, log or retain the header list outside the request.
     *
     * @author Simon Tian
     */
    @FunctionalInterface
    public interface CookieSink {
        void accept(List<String> headers, boolean successful);
    }

    /** Strict mode, including on the same navigation endpoint used by guests. */
    public JsonNode loginGet(HttpRequest request, Duration remaining, CookieSink sink)
            throws BilibiliApiException, InterruptedException {
        return exchange(request, remaining, false, Objects.requireNonNull(sink));
    }

    private JsonNode exchange(HttpRequest request, Duration remaining, boolean guest, CookieSink sink)
            throws BilibiliApiException, InterruptedException {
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
        var cookies = new AtomicReference<List<String>>(List.of());
        var pending = client.sendAsync(request, info -> {
            cookies.set(info.headers().allValues("Set-Cookie"));
            return new LimitedBodySubscriber(info);
        });
        boolean successful = false;
        try {
            // Bound the complete response, including stalls after the headers have arrived.
            var response = pending.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            var result = BilibiliApiResponse.parse(response.body(), guest);
            successful = true;
            return result;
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
        } finally {
            if (!cookies.get().isEmpty()) sink.accept(cookies.get(), successful);
        }
    }

    /** Fetch public navigation metadata without account credentials. */
    public JsonNode guestNavigation(Duration remaining) throws BilibiliApiException, InterruptedException {
        return exchange(HttpRequest.newBuilder(GUEST_NAVIGATION).GET().build(), remaining, true, (headers, ok) -> {});
    }
}
