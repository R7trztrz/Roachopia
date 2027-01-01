package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginQrCode;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CancellationException;

/**
 * Private handle for one login attempt. The QR payload URL is discarded after encoding.
 * All timestamps are in the same monotonic clock domain.
 *
 * @author Simon Tian
 */
final class QrChallenge implements AutoCloseable {
    static final Duration LIFETIME = Duration.ofSeconds(180);
    final UUID loginId;
    private final long issuedAt;
    private String key;
    private LoginQrCode code;

    QrChallenge(UUID loginId, long issuedAt, String key, LoginQrCode code) {
        this.loginId = loginId;
        this.issuedAt = issuedAt;
        this.key = key;
        this.code = code;
    }

    long remainingNanos(long now) {
        return Math.max(0, LIFETIME.toNanos() - (now - issuedAt));
    }

    private void check(long now) {
        if (key == null) throw new CancellationException();
        if (remainingNanos(now) == 0) {
            close();
            throw new LoginException(LoginException.Reason.QR_EXPIRED);
        }
    }

    synchronized String pollingKey(long now) {
        check(now);
        return key;
    }

    synchronized LoginQrCode code(long now) {
        check(now);
        return code;
    }

    @Override
    public synchronized void close() {
        key = null;
        code = null;
    }

    @Override public String toString() { return "QrChallenge[redacted]"; }
}
