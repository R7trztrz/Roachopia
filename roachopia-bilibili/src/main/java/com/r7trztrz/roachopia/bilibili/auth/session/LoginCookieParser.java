package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.LoginException;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

/**
 * Restricted cookie subset for fixed HTTPS origins. Never decode or log cookie values.
 *
 * @author Simon Tian
 */
final class LoginCookieParser {
    private static final int MAX_COOKIE_BYTES = 4096;

    private LoginCookieParser() {}

    /**
     * Replacement and deletion use the same name, domain and path tuple.
     *
     * @author Simon Tian
     */
    record Key(String name, String domain, String path) {
        @Override public String toString() { return "Key[redacted]"; }
    }

    /**
     * Values are sent only to HTTPS endpoints selected by LoginEndpoint.
     *
     * @author Simon Tian
     */
    record Cookie(Key key, boolean hostOnly, String value, Instant expiry, int bytes) {
        boolean matches(LoginEndpoint target) {
            String host = target.uri.getHost();
            String path = target.uri.getPath();
            String prefix = key.path();
            return target.sends(key.name())
                    && (host.equals(key.domain()) || !hostOnly && host.endsWith("." + key.domain()))
                    && (path.equals(prefix) || path.startsWith(prefix.endsWith("/") ? prefix : prefix + "/"));
        }

        @Override public String toString() { return "Cookie[redacted]"; }
    }

    static LoginException invalid() {
        return new LoginException(LoginException.Reason.PROTOCOL);
    }

    static Optional<Cookie> parse(LoginEndpoint origin, String line, Instant now) {
        int equals = line.indexOf('=');
        if (equals <= 0) {
            if (origin.accepts(line.strip())) throw invalid();
            return Optional.empty();
        }
        String name = line.substring(0, equals).strip();
        if (!origin.accepts(name)) return Optional.empty();
        // ASCII makes the wire and character bounds identical.
        if (line.length() > MAX_COOKIE_BYTES || line.chars().anyMatch(c -> c < 32 || c > 126)) throw invalid();
        String[] parts = line.substring(equals + 1).split(";", -1);
        String value = parts[0].strip();
        if (value.chars().anyMatch(c -> c == ' ' || c == '"' || c == ',' || c == '\\')) throw invalid();

        String host = origin.uri.getHost();
        String domain = host;
        String path = origin.uri.getPath();
        path = path.substring(0, Math.max(1, path.lastIndexOf('/')));
        boolean hostOnly = true;
        boolean explicitPath = false;
        String expires = null;
        String maxAge = null;
        for (int i = 1; i < parts.length; i++) {
            String[] pair = parts[i].strip().split("=", 2);
            String attribute = pair.length == 2 ? pair[1].strip() : "";
            switch (pair[0].strip().toLowerCase(Locale.ROOT)) {
                case "domain" -> {
                    if (!hostOnly) throw invalid();
                    domain = attribute.toLowerCase(Locale.ROOT);
                    if (domain.startsWith(".")) domain = domain.substring(1);
                    if (!host.equals(domain) && !domain.equals("bilibili.com")) throw invalid();
                    hostOnly = false;
                }
                case "path" -> {
                    if (explicitPath || !attribute.startsWith("/")) throw invalid();
                    path = attribute;
                    explicitPath = true;
                }
                case "max-age" -> {
                    if (maxAge != null) throw invalid();
                    maxAge = attribute;
                }
                case "expires" -> {
                    if (expires != null) throw invalid();
                    expires = attribute;
                }
                default -> { /* No script access and no non-HTTPS destinations. */ }
            }
        }
        Instant expiry = value.isEmpty() ? Instant.MIN : expiry(now, maxAge, expires);
        return Optional.of(new Cookie(new Key(name, domain, path), hostOnly, value, expiry, line.length()));
    }

    private static Instant expiry(Instant now, String maxAge, String expires) {
        try {
            if (maxAge != null) {
                if (!maxAge.matches("-?[0-9]+")) throw invalid();
                long seconds = Long.parseLong(maxAge);
                return seconds <= 0 ? Instant.MIN : now.plusSeconds(seconds);
            }
            if (expires == null) return Instant.MAX;
            return ZonedDateTime.parse(expires.replaceAll("(?<=\\d)-(?=[A-Za-z])|(?<=[A-Za-z])-(?=\\d)", " "),
                    DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (NumberFormatException | DateTimeException | ArithmeticException malformed) {
            throw invalid();
        }
    }
}
