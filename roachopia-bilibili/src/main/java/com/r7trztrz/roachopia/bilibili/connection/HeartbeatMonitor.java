package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.protocol.Packet;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketOperation;
import com.r7trztrz.roachopia.bilibili.protocol.PacketVersion;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;

import java.time.Duration;
import java.util.Optional;
import java.util.function.LongSupplier;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.TIMEOUT;
import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * Monotonic heartbeat state for one acknowledged room. The owner schedules the
 * next wake-up on its serial dispatcher and owns the socket and timer.
 *
 * @author Simon Tian
 */
final class HeartbeatMonitor {
    private static final long INTERVAL = SECONDS.toNanos(25);
    private static final long LIFETIME = SECONDS.toNanos(55);
    private final LongSupplier clock;
    private final long started;
    private long lastHealthy;
    private long lastSent;
    private long sent;
    private long replies;

    HeartbeatMonitor(LongSupplier clock) {
        this.clock = clock;
        started = clock.getAsLong();
        lastHealthy = started;
    }

    /** A delayed dispatcher sends once rather than replaying missed intervals. */
    boolean sendIfDue(Runnable send) {
        long now = checkedTime();
        if (sent > 0 && now - lastSent < INTERVAL) return false;
        send.run();
        lastSent = now;
        sent++;
        return true;
    }

    static byte[] request() {
        return PacketEncoder.encode(PacketOperation.HEARTBEAT, PacketVersion.CONTROL, new byte[0]);
    }

    /** Only a four-byte application heartbeat reply can renew the lease. */
    void accept(Packet packet) {
        long now = checkedTime();
        if (packet.operation() != PacketOperation.HEARTBEAT_REPLY
                || packet.body().remaining() != Integer.BYTES || replies >= sent) return;
        lastHealthy = now;
        replies++;
    }

    /** A silent peer must expire at 55 seconds, not at the next 25-second tick. */
    long nextDelayNanos() {
        long now = checkedTime();
        if (sent == 0) return 0;
        return Math.max(0, Math.min(INTERVAL - (now - lastSent), LIFETIME - (now - lastHealthy)));
    }

    private long checkedTime() {
        long now = clock.getAsLong();
        if (now - lastHealthy >= LIFETIME) throw new LiveConnectionException(TIMEOUT);
        return now;
    }

    Duration connectedFor() {
        return Duration.ofNanos(clock.getAsLong() - started);
    }

    Optional<Duration> sinceReply() {
        return replies == 0 ? Optional.empty() : Optional.of(Duration.ofNanos(clock.getAsLong() - lastHealthy));
    }

    long sent() {
        return sent;
    }

    long replies() {
        return replies;
    }
}
