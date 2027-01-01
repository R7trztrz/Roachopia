package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.session.LoginCookieParser.Cookie;
import com.r7trztrz.roachopia.bilibili.auth.session.LoginCookieParser.Key;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.auth.LoginException;

import java.net.http.HttpRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.stream.Collectors;

/**
 * One login attempt's private, in-memory credentials. No lock is held during network I/O.
 * A replacement attempt owns a fresh instance; closing this one is permanent.
 *
 * @author Simon Tian
 */
final class LoginCredentials implements AutoCloseable {
    private static final int MAX_COUNT = 32;
    private static final int MAX_BYTES = 32 * 1024;
    private final Clock clock;
    private final Map<Key, Cookie> stored = new LinkedHashMap<>();
    private boolean closed;
    private String expectedUid;
    private Thread worker;
    private Thread channelWorker;

    LoginCredentials() {
        this(Clock.systemUTC());
    }

    LoginCredentials(Clock clock) {
        this.clock = Objects.requireNonNull(clock);
    }

    synchronized void begin() {
        ensureOpen();
        if (worker != null) throw new IllegalStateException("Login request already active");
        worker = Thread.currentThread();
    }

    synchronized void finish() {
        worker = null;
        ensureOpen();
    }

    private void ensureOpen() {
        if (closed) throw new CancellationException();
    }

    private void prune(Instant now) {
        stored.values().removeIf(cookie -> !cookie.expiry().isAfter(now));
    }

    synchronized boolean hasSession() {
        ensureOpen();
        prune(clock.instant());
        return stored.values().stream().anyMatch(c -> c.key().name().equals("SESSDATA")
                && c.matches(LoginEndpoint.ACCOUNT));
    }

    private static boolean accountHint(Cookie cookie) {
        return cookie.key().name().equals("DedeUserID")
                && (cookie.matches(LoginEndpoint.ACCOUNT) || cookie.matches(LoginEndpoint.CHANNEL));
    }

    /** Check all in-scope account hints without exposing any cookie values to other packages. */
    synchronized void checkIdentity(String uid) {
        ensureOpen();
        prune(clock.instant());
        if (expectedUid != null && !expectedUid.equals(uid)) {
            throw new LoginException(LoginException.Reason.IDENTITY_MISMATCH);
        }
        for (var cookie : stored.values()) {
            if (accountHint(cookie) && !cookie.value().equals(uid)) {
                throw new LoginException(
                        LoginException.Reason.IDENTITY_MISMATCH);
            }
        }
    }

    synchronized void receive(LoginEndpoint origin, List<String> headers, boolean successful) {
        ensureOpen();
        Instant now = clock.instant();
        prune(now);
        var next = new LinkedHashMap<>(stored);
        String hint = expectedUid;
        for (String header : headers) {
            var parsed = LoginCookieParser.parse(origin, header, now);
            if (parsed.isEmpty()) continue;
            var cookie = parsed.get();
            if (!cookie.expiry().isAfter(now)) {
                next.remove(cookie.key());
            } else if (successful) {
                if (accountHint(cookie)) {
                    if (hint != null && !hint.equals(cookie.value())) {
                        throw new LoginException(LoginException.Reason.IDENTITY_MISMATCH);
                    }
                    hint = cookie.value();
                }
                next.put(cookie.key(), cookie);
                if (next.size() > MAX_COUNT || next.values().stream().mapToInt(Cookie::bytes).sum() > MAX_BYTES) {
                    throw LoginCookieParser.invalid();
                }
            }
        }
        expectedUid = hint;
        stored.clear();
        stored.putAll(next);
    }

    synchronized HttpRequest request(LoginEndpoint target, String key) {
        ensureOpen();
        var builder = target.request(key);
        prune(clock.instant());
        return attach(target, builder);
    }

    /** Only the fixed channel endpoint may receive the restricted cookie subset. */
    synchronized HttpRequest beginChannel(HttpRequest prepared, String uid) {
        ensureOpen();
        var endpoint = LoginEndpoint.CHANNEL;
        var uri = prepared.uri();
        if (!prepared.method().equals("GET") || prepared.bodyPublisher().isPresent()
                || uri.getRawQuery() == null || uri.getRawFragment() != null
                || !endpoint.uri.getScheme().equals(uri.getScheme())
                || !endpoint.uri.getRawAuthority().equals(uri.getRawAuthority())
                || !endpoint.uri.getRawPath().equals(uri.getRawPath())
                || prepared.headers().firstValue("Cookie").isPresent()
                || prepared.headers().firstValue("Authorization").isPresent()) {
            throw LoginCookieParser.invalid();
        }
        if (channelWorker != null) throw new IllegalStateException("Channel request already active");
        checkIdentity(uid);
        if (stored.values().stream().noneMatch(c -> c.matches(endpoint)
                && c.key().name().equals("SESSDATA") && !c.value().isBlank())) {
            throw new LiveConnectionException(LiveConnectionException.Reason.LOGIN_UNVERIFIED);
        }
        var request = attach(endpoint, HttpRequest.newBuilder(prepared, (name, value) -> true));
        channelWorker = Thread.currentThread();
        return request;
    }

    synchronized String joinDevice() {
        ensureOpen();
        prune(clock.instant());
        return stored.values().stream().filter(cookie -> cookie.matches(LoginEndpoint.CHANNEL)
                && cookie.key().name().equals("buvid3")).map(Cookie::value).findFirst().orElse("");
    }

    synchronized void finishChannel() {
        channelWorker = null;
        ensureOpen();
    }

    private HttpRequest attach(LoginEndpoint target, HttpRequest.Builder builder) {
        String header = stored.values().stream().filter(cookie -> cookie.matches(target))
                .sorted(Comparator.comparingInt((Cookie cookie) -> cookie.key().path().length()).reversed())
                .map(cookie -> cookie.key().name() + "=" + cookie.value())
                .collect(Collectors.joining("; "));
        if (!header.isEmpty()) builder.header("Cookie", header);
        return builder.build();
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        expectedUid = null;
        stored.clear();
        if (worker != null) worker.interrupt();
        if (channelWorker != null) channelWorker.interrupt();
    }

    @Override public String toString() { return "LoginCredentials[redacted]"; }
}
