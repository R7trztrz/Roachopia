package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.core.live.auth.SessionDiagnostics;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static com.r7trztrz.roachopia.tools.login.LoginPane.text;

/**
 * Render only aggregate session data. Never expose an account or login identifier.
 *
 * @author Simon Tian
 */
final class SessionReadout {
    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private SessionReadout() {}

    static String local(Instant time) { return LOCAL.format(time); }

    static String countdown(SessionDiagnostics data) {
        return data.nextCheck().map(next -> {
            long seconds = Math.max(0, Duration.between(Instant.now(), next).plusMillis(999).toSeconds());
            return "%02d:%02d".formatted(seconds / 60, seconds % 60);
        }).orElse("—");
    }

    static String report(SessionDiagnostics data) {
        return text("session.report").formatted(LOCAL.format(data.establishedAt()), data.uptime().toSeconds(),
                LOCAL.format(data.lastSuccess()), data.nextCheck().map(LOCAL::format).orElse("—"),
                data.lastDuration().toMillis(), data.manualRequests(), data.automaticRequests(), data.mergedRequests(),
                data.successes(), data.failures(), data.consecutiveFailures(), data.expirations(), data.retries(),
                data.lastFailure().map(value -> text("result." + value)).orElse("—"));
    }
}
