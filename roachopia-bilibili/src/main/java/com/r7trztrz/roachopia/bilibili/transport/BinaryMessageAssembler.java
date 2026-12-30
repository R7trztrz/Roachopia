package com.r7trztrz.roachopia.bilibili.transport;

import com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Optional;

/**
 * Reassembles binary callbacks for one WebSocket in receive order.
 * Confine this instance to one connection's serialized callbacks.
 *
 * @author Simon Tian
 */
final class BinaryMessageAssembler implements AutoCloseable {
    private static final byte[] EMPTY = new byte[0];
    private byte[] buffer = EMPTY;
    private int size;
    private boolean closed;

    /**
     * Consumes the remaining bytes before the callback returns. Only the final
     * fragment transfers an independent message to the decoder. An oversized
     * message permanently invalidates this assembler and requires disconnection.
     */
    Optional<byte[]> append(ByteBuffer fragment, boolean last) throws IOException {
        if (closed) {
            throw new IllegalStateException("Assembler is closed");
        }
        int length = fragment.remaining();
        if (length > PacketDecoder.MAX_MESSAGE_BYTES - size) {
            close();
            throw new IOException("WebSocket message exceeds the receive limit");
        }

        int required = size + length;
        if (last) {
            // Transfer an exact-sized array without retaining it for the next message.
            byte[] message = buffer.length == required ? buffer : Arrays.copyOf(buffer, required);
            fragment.get(message, size, length);
            buffer = EMPTY;
            size = 0;
            return Optional.of(message);
        }

        if (required > buffer.length) {
            int capacity = Math.max(required, Math.min(PacketDecoder.MAX_MESSAGE_BYTES, buffer.length * 2));
            buffer = Arrays.copyOf(buffer, capacity);
        }
        fragment.get(buffer, size, length);
        size = required;
        return Optional.empty();
    }

    /** Discard any incomplete message on close or transport failure. */
    @Override
    public void close() {
        closed = true;
        buffer = EMPTY;
        size = 0;
    }
}
