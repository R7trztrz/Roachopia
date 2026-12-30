package com.r7trztrz.roachopia.bilibili.protocol;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.zip.DeflaterOutputStream;

import static com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder.*;
import static com.r7trztrz.roachopia.bilibili.protocol.PacketOperation.MESSAGE;
import static com.r7trztrz.roachopia.bilibili.protocol.PacketVersion.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Uses synthetic wire fixtures only. Limits apply independently to each complete message.
 *
 * @author Simon Tian
 */
class PacketDecoderTest {
    private static final byte[] EMPTY = PacketEncoder.encode(MESSAGE, NORMAL, new byte[0]);

    private static byte[] concat(byte[]... packets) {
        var result = new ByteArrayOutputStream();
        for (var packet : packets) {
            result.writeBytes(packet);
        }
        return result.toByteArray();
    }

    private static byte[] zlib(byte[]... packets) throws IOException {
        var result = new ByteArrayOutputStream();
        try (var compressor = new DeflaterOutputStream(result)) {
            for (var packet : packets) {
                compressor.write(packet);
            }
        }
        return PacketEncoder.encode(MESSAGE, ZLIB, result.toByteArray());
    }

    private static byte[] sized(int size) {
        return PacketEncoder.encode(MESSAGE, NORMAL, new byte[size - Packet.HEADER_BYTES]);
    }

    private static byte[] repeated(int count) {
        var buffer = ByteBuffer.allocate(EMPTY.length * count);
        for (int i = 0; i < count; i++) {
            buffer.put(EMPTY);
        }
        return buffer.array();
    }

    private static void rejects(byte[] message) {
        assertThrows(PacketDecodeException.class, () -> decode(message));
    }

    @Test
    void preservesSequenceAndUnknownCodeAndSkipsHeaderExtensions() throws Exception {
        byte[] extended = HexFormat.of().parseHex("0000001300120000ffffffff80000001abcd2a");
        var packets = decode(concat(EMPTY, extended, EMPTY));
        assertEquals(3, packets.size());
        Packet packet = packets.get(1);
        assertEquals(PacketOperation.UNKNOWN, packet.operation());
        assertEquals(-1, packet.operationCode());
        assertEquals(0x80000001, packet.sequence());
        assertEquals(1, packet.body().remaining());
        assertEquals(42, packet.body().get());
    }

    @Test
    void unknownOperationRetainsItsActualNumber() throws Exception {
        var wire = EMPTY.clone();
        ByteBuffer.wrap(wire).putInt(8, 123456);
        var packet = decode(wire).get(0);
        assertEquals(PacketOperation.UNKNOWN, packet.operation());
        assertEquals(123456, packet.operationCode());
    }

    @Test
    void mixedNestedEnvelopesPreserveLeafOrder() throws Exception {
        // Brotli fixture from the offline experiment containing one normal "{}" message.
        var brotli = PacketEncoder.encode(MESSAGE, BROTLI,
                Base64.getDecoder().decode("iwiAAAAAEgAQAAAAAAAFAAAAAXt9Aw=="));
        byte[] first = PacketEncoder.encode(MESSAGE, NORMAL, "one".getBytes(UTF_8));
        byte[] last = PacketEncoder.encode(MESSAGE, NORMAL, "three".getBytes(UTF_8));
        var result = decodeMeasured(concat(zlib(first, brotli), last));
        assertEquals(first.length + brotli.length + EMPTY.length + 2, result.expandedBytes());
        var packets = result.packets();
        assertEquals(3, packets.size());
        assertEquals("one", UTF_8.decode(packets.get(0).body()).toString());
        assertEquals("{}", UTF_8.decode(packets.get(1).body()).toString());
        assertEquals("three", UTF_8.decode(packets.get(2).body()).toString());
        assertTrue(packets.stream().allMatch(packet -> packet.version() == NORMAL));
    }

    @Test
    void rejectsBadLengthsOrUnsignedHeaderOverflow() {
        rejects(new byte[0]);
        rejects(new byte[15]);
        for (int size : new int[]{-1, 0, 15, 17, Integer.MAX_VALUE}) {
            rejects(ByteBuffer.wrap(EMPTY.clone()).putInt(0, size).array());
        }
        for (int header : new int[]{0, 15, 17, 65535}) {
            rejects(ByteBuffer.wrap(EMPTY.clone()).putShort(4, (short) header).array());
        }
    }

    @Test
    void lateMalformedPacketInvalidatesWholeBatch() throws Exception {
        var unknownVersion = ByteBuffer.wrap(EMPTY.clone()).putShort(6, (short) 65535).array();
        rejects(concat(EMPTY, unknownVersion));
        rejects(concat(EMPTY, new byte[1]));
        rejects(zlib(EMPTY, unknownVersion));
        assertEquals(1, decode(EMPTY).size());
    }

    @Test
    void rejectsEmptyCorruptAndTruncatedStreams() throws Exception {
        rejects(zlib());
        for (var version : new PacketVersion[]{ZLIB, BROTLI}) {
            rejects(PacketEncoder.encode(MESSAGE, version, new byte[0]));
            rejects(PacketEncoder.encode(MESSAGE, version, new byte[]{-1, -1}));
        }
        var wire = zlib(EMPTY);
        var truncated = Arrays.copyOf(wire, wire.length - 1);
        rejects(ByteBuffer.wrap(truncated).putInt(truncated.length).array());
        var trailing = Arrays.copyOf(wire, wire.length + 1);
        rejects(ByteBuffer.wrap(trailing).putInt(trailing.length).array());
    }

    @Test
    void boundsMessageBeforeReadingHeaders() throws Exception {
        assertEquals(1, decode(sized(MAX_MESSAGE_BYTES)).size());
        rejects(sized(MAX_MESSAGE_BYTES + 1));
    }

    @Test
    void countsEnvelopesAsWellAsLeaves() throws Exception {
        assertEquals(MAX_PACKETS, decode(repeated(MAX_PACKETS)).size());
        rejects(repeated(MAX_PACKETS + 1));
        assertEquals(MAX_PACKETS - 1, decode(zlib(repeated(MAX_PACKETS - 1))).size());
        rejects(zlib(repeated(MAX_PACKETS)));
    }

    @Test
    void twoCompressionLevelsAreAllowedButThreeAreRejected() throws Exception {
        assertEquals(1, decode(zlib(zlib(EMPTY))).size());
        rejects(zlib(zlib(zlib(EMPTY))));
    }

    @Test
    void sharesExpansionBudgetAcrossSiblingsAndResetsItPerMessage() throws Exception {
        var half = zlib(sized(MAX_EXPANDED_BYTES / 2));
        assertEquals(2, decode(concat(half, half)).size());
        rejects(concat(half, zlib(sized(MAX_EXPANDED_BYTES / 2 + 1))));
        assertEquals(2, decode(concat(half, half)).size());
    }

    @Test
    void intermediateExpansionCountsAgainstTheSameBudget() throws Exception {
        byte[] full = zlib(sized(MAX_EXPANDED_BYTES));
        assertEquals(1, decode(full).size());
        rejects(zlib(full));
        rejects(zlib(sized(MAX_EXPANDED_BYTES + 1)));
    }
}
