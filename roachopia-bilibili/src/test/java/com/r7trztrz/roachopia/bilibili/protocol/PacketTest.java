package com.r7trztrz.roachopia.bilibili.protocol;

import org.junit.jupiter.api.Test;

import java.nio.ByteOrder;
import java.nio.ReadOnlyBufferException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks that readers cannot corrupt a packet or advance each other's cursors.
 *
 * @author Simon Tian
 */
class PacketTest {
    @Test
    void payloadIsIndependentOfTheWireAndReadOnly() throws Exception {
        var wire = PacketEncoder.encode(PacketOperation.MESSAGE, PacketVersion.NORMAL, new byte[]{1, 2});
        var packet = PacketDecoder.decode(wire).get(0);
        wire[16] = 9;
        var first = packet.body();
        assertTrue(first.isReadOnly());
        assertFalse(first.hasArray());
        assertEquals(ByteOrder.BIG_ENDIAN, first.order());
        assertEquals(1, first.get());
        assertThrows(ReadOnlyBufferException.class, () -> first.put((byte) 0));
        assertEquals(0, packet.body().position());
        assertEquals(0x0102, packet.body().getShort());
    }

    @Test
    void decodedBatchIsUnmodifiable() throws Exception {
        var wire = PacketEncoder.encode(PacketOperation.HEARTBEAT_REPLY, PacketVersion.CONTROL, new byte[0]);
        var batch = PacketDecoder.decode(wire);
        assertThrows(UnsupportedOperationException.class, batch::clear);
        assertEquals(0, batch.get(0).body().remaining());
    }
}
