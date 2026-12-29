package com.r7trztrz.roachopia.bilibili.protocol;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * An immutable decoded leaf packet. The body owns its bytes and each reader
 * receives an independent cursor. Raw operation and sequence bits are preserved.
 *
 * @author Simon Tian
 */
public final class Packet {
    static final int HEADER_BYTES = 16;

    private final int operationCode;
    private final PacketVersion version;
    private final int sequence;
    private final byte[] body;

    Packet(int operationCode, PacketVersion version, int sequence, ByteBuffer payload) {
        this.operationCode = operationCode;
        this.version = version;
        this.sequence = sequence;
        body = new byte[payload.remaining()];
        payload.get(body);
    }

    public int operationCode() {
        return operationCode;
    }

    public PacketOperation operation() {
        return PacketOperation.fromCode(operationCode);
    }

    public PacketVersion version() {
        return version;
    }

    public int sequence() {
        return sequence;
    }

    public ByteBuffer body() {
        return ByteBuffer.wrap(body).asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN);
    }
}
