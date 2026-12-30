package com.r7trztrz.roachopia.bilibili.protocol;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies byte-level framing independently of the decoder and round-trips known operations.
 *
 * @author Simon Tian
 */
class PacketEncoderTest {
    @Test
    void encodesEmptyHeartbeatWithStandardHeaderAndSequence() {
        var wire = PacketEncoder.encode(PacketOperation.HEARTBEAT, PacketVersion.CONTROL, new byte[0]);
        assertArrayEquals(HexFormat.of().parseHex("00000010001000010000000200000001"), wire);
    }

    @Test
    void includesPayloadLengthAndCopiesBody() {
        byte[] body = {0x7b, 0x7d};
        var wire = PacketEncoder.encode(PacketOperation.AUTH, PacketVersion.CONTROL, body);
        body[0] = 0;
        assertArrayEquals(HexFormat.of().parseHex("000000120010000100000007000000017b7d"), wire);
    }

    @ParameterizedTest
    @EnumSource(value = PacketOperation.class, mode = EnumSource.Mode.EXCLUDE, names = "UNKNOWN")
    void roundTripsKnownOperations(PacketOperation operation) throws Exception {
        var version = operation == PacketOperation.MESSAGE ? PacketVersion.NORMAL : PacketVersion.CONTROL;
        var packet = PacketDecoder.decode(PacketEncoder.encode(operation, version, new byte[]{42})).get(0);
        assertEquals(operation, packet.operation());
        assertEquals(operation.code(), packet.operationCode());
        assertEquals(version, packet.version());
        assertEquals(1, packet.sequence());
        assertEquals(42, packet.body().get());
    }

    @Test
    void refusesPlaceholderOperation() {
        assertThrows(IllegalArgumentException.class,
                () -> PacketEncoder.encode(PacketOperation.UNKNOWN, PacketVersion.NORMAL, new byte[0]));
    }
}
