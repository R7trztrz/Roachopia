package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.protocol.Packet;
import com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketOperation;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static com.r7trztrz.roachopia.bilibili.protocol.PacketOperation.*;
import static com.r7trztrz.roachopia.bilibili.protocol.PacketVersion.CONTROL;
import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.TIMEOUT;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Drives cadence, expiry and late replies without sleeping or contacting the platform.
 *
 * @author Simon Tian
 */
class HeartbeatMonitorTest {
    private final AtomicLong now = new AtomicLong();
    private final HeartbeatMonitor monitor = new HeartbeatMonitor(now::get);

    private Packet packet(PacketOperation op, int length) throws IOException {
        return PacketDecoder.decode(PacketEncoder.encode(op, CONTROL, new byte[length])).get(0);
    }

    private void at(long seconds) {
        now.set(SECONDS.toNanos(seconds));
    }

    @Test
    void distinguishesJoinedTimeFromTheLatestValidReply() throws IOException {
        assertTrue(monitor.sinceReply().isEmpty());
        monitor.sendIfDue(() -> {});
        at(4);
        monitor.accept(packet(HEARTBEAT_REPLY, 4));
        at(12);
        assertEquals(Duration.ofSeconds(12), monitor.connectedFor());
        assertEquals(Duration.ofSeconds(8), monitor.sinceReply().orElseThrow());
    }

    @Test
    void sendsImmediatelyThenEveryTwentyFiveSeconds() {
        assertEquals(0, monitor.nextDelayNanos());
        assertTrue(monitor.sendIfDue(() -> {}));
        at(24);
        assertFalse(monitor.sendIfDue(() -> fail("early send")));
        assertEquals(SECONDS.toNanos(1), monitor.nextDelayNanos());
        at(25);
        assertTrue(monitor.sendIfDue(() -> {}));
        at(50);
        assertTrue(monitor.sendIfDue(() -> {}));
        assertEquals(3, monitor.sent());
        assertEquals(SECONDS.toNanos(5), monitor.nextDelayNanos());
        at(55);
        assertEquals(TIMEOUT, assertThrows(LiveConnectionException.class,
                () -> monitor.sendIfDue(() -> fail("expired"))).reason());
    }

    @Test
    void replyRefreshesDeadlineWithoutMovingNextSend() throws IOException {
        monitor.sendIfDue(() -> {});
        at(10);
        monitor.accept(packet(HEARTBEAT_REPLY, 4));
        assertEquals(1, monitor.replies());
        assertEquals(SECONDS.toNanos(15), monitor.nextDelayNanos());
        at(25);
        monitor.sendIfDue(() -> {});
        at(50);
        monitor.sendIfDue(() -> {});
        at(55);
        assertEquals(SECONDS.toNanos(10), monitor.nextDelayNanos());
        at(65);
        assertEquals(TIMEOUT, assertThrows(LiveConnectionException.class, monitor::nextDelayNanos).reason());
    }

    @Test
    void ignoresBusinessTrafficMalformedAndUnsolicitedReplies() throws IOException {
        monitor.accept(packet(HEARTBEAT_REPLY, 4));
        monitor.sendIfDue(() -> {});
        at(54);
        monitor.accept(packet(MESSAGE, 4));
        monitor.accept(packet(HEARTBEAT_REPLY, 0));
        monitor.accept(packet(HEARTBEAT_REPLY, 5));
        assertEquals(0, monitor.replies());
        at(55);
        var valid = packet(HEARTBEAT_REPLY, 4);
        assertEquals(TIMEOUT, assertThrows(LiveConnectionException.class, () -> monitor.accept(valid)).reason());
        assertEquals(0, monitor.replies());
    }

    @Test
    void extraReplyCannotExtendHealthWithoutAnotherSend() throws IOException {
        monitor.sendIfDue(() -> {});
        var valid = packet(HEARTBEAT_REPLY, 4);
        monitor.accept(valid);
        at(40);
        monitor.accept(valid);
        assertEquals(1, monitor.replies());
        at(55);
        assertThrows(LiveConnectionException.class, monitor::nextDelayNanos);
    }

    @Test
    void delayedWakeUpDoesNotBurstOrCountFailedWrites() {
        monitor.sendIfDue(() -> {});
        at(51);
        assertTrue(monitor.sendIfDue(() -> {}));
        assertFalse(monitor.sendIfDue(() -> fail("catch-up burst")));
        assertEquals(SECONDS.toNanos(4), monitor.nextDelayNanos());
        var other = new HeartbeatMonitor(now::get);
        assertThrows(IllegalStateException.class, () -> other.sendIfDue(() -> {
            throw new IllegalStateException();
        }));
        assertEquals(0, other.sent());
    }
}
