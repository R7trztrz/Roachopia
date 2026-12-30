package com.r7trztrz.roachopia.bilibili.protocol;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Frames an already serialized body. The version describes the supplied bytes;
 * this encoder does not compress or interpret application payloads.
 *
 * @author Simon Tian
 */
public final class PacketEncoder {
    private static final int DEFAULT_SEQUENCE = 1;

    private PacketEncoder() {
    }

    public static byte[] encode(PacketOperation operation, PacketVersion version, byte[] body) {
        if (operation == PacketOperation.UNKNOWN) {
            throw new IllegalArgumentException("Cannot encode an unknown operation");
        }
        return ByteBuffer.allocate(Math.addExact(Packet.HEADER_BYTES, body.length))
                .order(ByteOrder.BIG_ENDIAN)
                .putInt(Packet.HEADER_BYTES + body.length)
                .putShort((short) Packet.HEADER_BYTES)
                .putShort((short) version.code())
                .putInt(operation.code())
                .putInt(DEFAULT_SEQUENCE)
                .put(body)
                .array();
    }
}
