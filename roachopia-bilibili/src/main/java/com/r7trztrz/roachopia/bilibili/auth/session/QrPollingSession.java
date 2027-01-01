package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.qr.QrPollStatus;

import java.util.function.LongSupplier;
import static java.util.concurrent.TimeUnit.NANOSECONDS;

/**
 * Consume only current, accepted replies. Each challenge starts unscanned.
 *
 * @author Simon Tian
 */
final class QrPollingSession {
    /**
     * Dispatcher actions deliberately separate mobile confirmation from authentication.
     *
     * @author Simon Tian
     */
    enum Action { UNCHANGED, SHOW_CODE, HIDE_CODE, VERIFY, EXPIRE, REJECT }

    private final LoginMetrics metrics;
    private final LongSupplier clock;
    private boolean scanned;

    QrPollingSession(LoginMetrics metrics, LongSupplier clock) {
        this.metrics = metrics;
        this.clock = clock;
    }

    Action accept(QrPollStatus reply) {
        return switch (reply) {
            case WAITING -> {
                metrics.waiting++;
                if (!scanned) yield Action.UNCHANGED;
                scanned = false;
                metrics.regressions++;
                yield Action.SHOW_CODE;
            }
            case SCANNED -> {
                metrics.scanned++;
                if (scanned) yield Action.UNCHANGED;
                scanned = true;
                metrics.scan = clock.getAsLong();
                metrics.scanMillis = NANOSECONDS.toMillis(metrics.scan - metrics.issued);
                yield Action.HIDE_CODE;
            }
            case CONFIRMED -> {
                metrics.confirmed++;
                metrics.confirmation = clock.getAsLong();
                if (scanned) metrics.confirmationMillis = NANOSECONDS.toMillis(metrics.confirmation - metrics.scan);
                yield Action.VERIFY;
            }
            case EXPIRED -> Action.EXPIRE;
            case UNKNOWN -> {
                metrics.unknown++;
                yield Action.REJECT;
            }
        };
    }
}
