package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.auth.room.RoomOwnership;
import com.r7trztrz.roachopia.bilibili.auth.room.RoomOwnershipVerifier;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.time.Duration;
import java.util.Optional;

/**
 * Dispatcher-confined accounting and one extra channel refresh per logical connection.
 *
 * @author Simon Tian
 */
final class LoginJoinTracker {
    private final boolean authenticated;
    private RoomOwnership ownership;
    private long attempts, joined, checks, denials, stops, rejected, tokens;
    private Duration elapsed = Duration.ZERO;
    private boolean running;
    private long started;

    LoginJoinTracker(boolean authenticated) {
        this.authenticated = authenticated;
    }

    void begin() { if (authenticated) attempts++; }

    void prepared(ConnectionPlan plan) {
        if (plan.identity() instanceof JoinIdentity.Authenticated account) {
            ownership = RoomOwnershipVerifier.verify(account.snapshot(), plan.room()).ownership();
            tokens++;
        }
    }

    void joined() {
        if (!authenticated) return;
        joined++;
        running = true;
        started = System.nanoTime();
    }

    void released() {
        elapsed = duration();
        running = false;
    }

    private Duration duration() {
        return running ? elapsed.plusNanos(System.nanoTime() - started) : elapsed;
    }

    void denied(Reason reason) {
        if (reason == Reason.ROOM_NOT_OWNED || reason == Reason.ROOM_OWNERSHIP_UNKNOWN) {
            ownership = reason == Reason.ROOM_NOT_OWNED ? RoomOwnership.OTHER_OWNER : RoomOwnership.UNKNOWN;
            denials++;
        }
    }

    void stopped() { stops++; }

    boolean rejected() {
        rejected++;
        if (rejected > 1) return false;
        checks++;
        return true;
    }

    LoginConnectionDiagnostics snapshot() {
        return new LoginConnectionDiagnostics(authenticated, Optional.ofNullable(ownership), attempts, joined, checks,
                denials, stops, rejected, Math.max(0, tokens - 1), duration());
    }
}
