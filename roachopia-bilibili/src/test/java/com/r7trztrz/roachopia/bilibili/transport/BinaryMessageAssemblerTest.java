package com.r7trztrz.roachopia.bilibili.transport;

import com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketOperation;
import com.r7trztrz.roachopia.bilibili.protocol.PacketVersion;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;

import static com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder.MAX_MESSAGE_BYTES;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks callback ownership, packet boundaries and per-message receive limits.
 *
 * @author Simon Tian
 */
class BinaryMessageAssemblerTest {
    private final BinaryMessageAssembler assembler = new BinaryMessageAssembler();

    @Test
    void consumesOnlyRemainingBytesAndDoesNotRetainTheSource() throws IOException {
        var source = ByteBuffer.wrap(new byte[]{0, 1, 2, 3}, 1, 2);
        byte[] message = assembler.append(source, true).orElseThrow();
        assertFalse(source.hasRemaining());
        source.put(1, (byte) 9);
        assertArrayEquals(new byte[]{1, 2}, message);
    }

    @Test
    void copiesNonFinalFragmentsAndSeparatesConsecutiveMessages() throws IOException {
        var part = ByteBuffer.allocateDirect(2).putShort((short) 258).flip();
        assertTrue(assembler.append(part.asReadOnlyBuffer(), false).isEmpty());
        part.putShort(0, (short) 0);
        assertTrue(assembler.append(ByteBuffer.wrap(new byte[]{3}), false).isEmpty());
        var first = assembler.append(ByteBuffer.allocate(0), true).orElseThrow();
        var second = assembler.append(ByteBuffer.wrap(new byte[]{4}), true).orElseThrow();
        assertArrayEquals(new byte[]{1, 2, 3}, first);
        assertArrayEquals(new byte[]{4}, second);
    }

    @Test
    void reassemblesTwoPacketsEvenWhenFragmentsSplitTheirHeaders() throws IOException {
        byte[] a = PacketEncoder.encode(PacketOperation.HEARTBEAT_REPLY, PacketVersion.CONTROL, new byte[4]);
        byte[] b = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, new byte[]{1});
        byte[] wire = ByteBuffer.allocate(a.length + b.length).put(a).put(b).array();
        assertTrue(assembler.append(ByteBuffer.wrap(wire, 0, 3), false).isEmpty());
        assertTrue(assembler.append(ByteBuffer.wrap(wire, 3, a.length), false).isEmpty());
        var message = assembler.append(ByteBuffer.wrap(wire, a.length + 3, b.length - 3), true);
        var packets = PacketDecoder.decode(message.orElseThrow());
        assertEquals(2, packets.size());
        assertEquals(PacketOperation.HEARTBEAT_REPLY, packets.get(0).operation());
        assertEquals(PacketOperation.MESSAGE, packets.get(1).operation());
    }

    @Test
    void distinguishesAnEmptyMessageFromAnIncompleteOne() throws IOException {
        assertTrue(assembler.append(ByteBuffer.allocate(0), false).isEmpty());
        assertEquals(0, assembler.append(ByteBuffer.allocate(0), true).orElseThrow().length);
    }

    @Test
    void acceptsExactlyTheLimitAndStartsTheNextMessageAtZero() throws IOException {
        var half = ByteBuffer.allocate(MAX_MESSAGE_BYTES / 2);
        assertTrue(assembler.append(half.duplicate(), false).isEmpty());
        assertEquals(MAX_MESSAGE_BYTES, assembler.append(half, true).orElseThrow().length);
        assertEquals(1, assembler.append(ByteBuffer.allocate(1), true).orElseThrow().length);
    }

    @Test
    void rejectsOneExcessByteBeforeCopyingEvenWithoutTheFinalFlag() throws IOException {
        assertTrue(assembler.append(ByteBuffer.allocate(MAX_MESSAGE_BYTES), false).isEmpty());
        var excess = ByteBuffer.allocate(1);
        assertThrows(IOException.class, () -> assembler.append(excess, false));
        assertEquals(0, excess.position());
        assertThrows(IllegalStateException.class, () -> assembler.append(excess, true));
    }

    @Test
    void rejectsOversizedSingleCallback() {
        var oversized = ByteBuffer.allocate(MAX_MESSAGE_BYTES + 1);
        assertThrows(IOException.class, () -> assembler.append(oversized, true));
        assertEquals(0, oversized.position());
    }

    @Test
    void closingTwiceDiscardsPartialMessageAndRejectsLateCallbacks() throws IOException {
        assertTrue(assembler.append(ByteBuffer.allocate(1), false).isEmpty());
        assembler.close();
        assembler.close();
        assertThrows(IllegalStateException.class, () -> assembler.append(ByteBuffer.allocate(1), true));
    }
}
