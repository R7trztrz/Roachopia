package com.r7trztrz.roachopia.bilibili.session;

import com.r7trztrz.roachopia.bilibili.event.BilibiliCommand;
import com.r7trztrz.roachopia.bilibili.protocol.Packet;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketOperation;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static com.r7trztrz.roachopia.bilibili.protocol.PacketOperation.*;
import static com.r7trztrz.roachopia.bilibili.protocol.PacketVersion.NORMAL;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Moves each executor forward independently to reproduce close and decode races.
 *
 * @author Simon Tian
 */
class PacketDispatcherTest implements PacketListener {
    private final ArrayDeque<Runnable> network = new ArrayDeque<>();
    private final ArrayDeque<Runnable> serial = new ArrayDeque<>();
    private final PacketDispatcher packets = new PacketDispatcher(network::add, serial::add, this);
    private final List<Integer> events = new ArrayList<>();
    private boolean joined;
    private boolean reject;

    private static byte[] batch(PacketOperation... operations) {
        var bytes = new ByteArrayOutputStream();
        for (int i = 0; i < operations.length; i++) {
            byte[] body = operations[i] == MESSAGE
                    ? ("{\"cmd\":\"TEST_" + i + "\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8)
                    : new byte[]{(byte) i};
            bytes.writeBytes(PacketEncoder.encode(operations[i], NORMAL, body));
        }
        return bytes.toByteArray();
    }

    private CompletableFuture<Void> consume(byte[] bytes) {
        var done = packets.onMessage(bytes).toCompletableFuture();
        network.remove().run();
        serial.remove().run();
        assertTrue(done.isDone());
        return done;
    }

    private void assertFailure(Reason reason, CompletableFuture<Void> done) {
        var error = assertThrows(CompletionException.class, done::join);
        assertEquals(reason, assertInstanceOf(LiveConnectionException.class, error.getCause()).reason());
    }

    @Test
    void checksMembershipPerPacketAndHoldsDemandThroughDelivery() {
        var wire = batch(MESSAGE, HEARTBEAT_REPLY, AUTH_REPLY, MESSAGE, HEARTBEAT_REPLY, AUTH_REPLY, MESSAGE);
        var done = packets.onMessage(wire).toCompletableFuture();
        assertFalse(done.isDone());
        assertTrue(serial.isEmpty());
        network.remove().run();
        assertFalse(done.isDone());
        assertTrue(events.isEmpty());
        assertThrows(IllegalStateException.class, () -> packets.onMessage(wire));
        serial.remove().run();
        assertTrue(done.isDone());
        done.join();
        assertEquals(List.of(2, 3, 4, 6), events);
        assertEquals(7, packets.decodedPackets());
    }

    @Test
    void doesNotPublishValidPrefixOfMalformedBatch() {
        var valid = batch(AUTH_REPLY);
        consume(java.util.Arrays.copyOf(valid, valid.length + 1)).join();
        assertFalse(joined);
        assertTrue(events.isEmpty());
        assertEquals(1, packets.decodeFailures());
        assertEquals(0, packets.decodedPackets());
    }

    @Test
    void validBatchResetsStreakEvenIfFiltered() {
        byte[] bad = {1};
        consume(bad).join();
        consume(bad).join();
        consume(batch(MESSAGE)).join();
        consume(bad).join();
        consume(bad).join();
        assertFailure(Reason.PROTOCOL, consume(bad));
        assertEquals(5, packets.decodeFailures());
        assertTrue(events.isEmpty());
    }

    @Test
    void ignoresOutboundAndUnknownOperationsWithoutLosingLaterPackets() {
        joined = true;
        var wire = batch(MESSAGE, AUTH, HEARTBEAT, MESSAGE);
        ByteBuffer.wrap(wire).putInt(8, 999);
        consume(wire).join();
        assertEquals(1, packets.unknownPackets());
        assertEquals(List.of(3), events);
    }

    @Test
    void handshakeRefusalStopsTheBatchImmediately() {
        reject = true;
        assertFailure(Reason.ACCESS_DENIED, consume(batch(AUTH_REPLY, MESSAGE)));
        assertFalse(joined);
        assertEquals(0, packets.decodeFailures());
        assertTrue(events.isEmpty());
    }

    @Test
    void localCloseBeforeWorkerStartsCancelsWithoutDelivering() {
        var done = packets.onMessage(batch(AUTH_REPLY)).toCompletableFuture();
        packets.onLocalClose();
        network.remove().run();
        assertTrue(done.isCompletedExceptionally());
        assertTrue(serial.isEmpty());
        assertTrue(events.isEmpty());
    }

    @Test
    void remoteCloseInvalidatesQueuedResultAndSuppressesLaterFailure() {
        var done = packets.onMessage(batch(AUTH_REPLY)).toCompletableFuture();
        network.remove().run();
        packets.onClosed(1000);
        packets.onFailure(Reason.NETWORK);
        serial.remove().run();
        assertTrue(done.isCompletedExceptionally());
        assertEquals(List.of(1000), events);
        assertFalse(joined);
    }

    @Test
    void shutdownDuringMalformedDecodeDoesNotStrandDemandOrThrowOnWorker() {
        var closing = new PacketDispatcher(network::add, command -> {
            throw new java.util.concurrent.RejectedExecutionException();
        }, this);
        var done = closing.onMessage(new byte[0]).toCompletableFuture();
        assertDoesNotThrow(network.remove()::run);
        assertTrue(done.isCompletedExceptionally());
        assertTrue(events.isEmpty());
    }

    @Test
    void failedAttemptDiscardsQueuedDecodeError() {
        var done = packets.onMessage(new byte[0]).toCompletableFuture();
        network.remove().run();
        packets.onFailure(Reason.TIMEOUT);
        serial.remove().run();
        assertTrue(done.isCompletedExceptionally());
        assertEquals(0, packets.decodeFailures());
        assertEquals(List.of(-1), events);
    }

    @Override
    public void onOpen() {}

    @Override
    public boolean isJoined() {
        return joined;
    }

    @Override
    public void onAuthReply(Packet packet) {
        if (reject) throw new LiveConnectionException(Reason.ACCESS_DENIED);
        joined = true;
        events.add((int) packet.body().get());
    }

    @Override
    public void onHeartbeatReply(Packet packet) {
        events.add((int) packet.body().get());
    }

    @Override
    public void onBusinessMessage(BilibiliCommand command) {
        events.add(Integer.parseInt(command.name().substring(5)));
    }

    @Override
    public void onClosed(int statusCode) {
        events.add(statusCode);
    }

    @Override
    public void onFailure(Reason reason) {
        events.add(-1);
    }
}
