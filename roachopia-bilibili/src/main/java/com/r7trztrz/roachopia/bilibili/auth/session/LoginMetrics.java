package com.r7trztrz.roachopia.bilibili.auth.session;

import java.util.concurrent.TimeUnit;

/**
 * Dispatcher-confined counters. Counts span attempts; timings describe only the current one.
 *
 * @author Simon Tian
 */
final class LoginMetrics {
    long polls, waiting, scanned, confirmed, expired, transitions, regressions, retries, unknown, discarded;
    long start, issued, scan, confirmation, retryAt;
    long issueMillis, scanMillis, confirmationMillis, verifyMillis;
    int retry;
    boolean room, avatar, finishing;

    void reset(long now) {
        start = now;
        issueMillis = scanMillis = confirmationMillis = verifyMillis = -1;
        retry = 0;
        room = avatar = finishing = false;
    }

    LoginDiagnostics snapshot(long now) {
        long wait = retry == 0 ? 0 : Math.max(0, retryAt - now);
        return new LoginDiagnostics(polls, waiting, scanned, confirmed, expired, transitions, regressions,
                retries, unknown, discarded, retry, TimeUnit.NANOSECONDS.toSeconds(wait + 999_999_999),
                issueMillis, scanMillis, confirmationMillis, verifyMillis, room, avatar, finishing);
    }
}
