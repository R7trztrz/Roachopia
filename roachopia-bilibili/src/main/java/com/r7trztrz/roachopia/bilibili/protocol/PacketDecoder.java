package com.r7trztrz.roachopia.bilibili.protocol;

import org.brotli.dec.BrotliInputStream;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * Decodes one reassembled WebSocket message. Envelopes and leaves share a packet
 * budget, and every expansion, including intermediate results, consumes bytes.
 * No partial results escape if a later packet is malformed.
 *
 * @author Simon Tian
 */
public final class PacketDecoder {
    public static final int MAX_MESSAGE_BYTES = 4 * 1024 * 1024;
    static final int MAX_EXPANDED_BYTES = 4 * 1024 * 1024;
    static final int MAX_PACKETS = 4096;
    static final int MAX_DEPTH = 2;

    private final List<Packet> packets = new ArrayList<>();
    private int remainingBytes = MAX_EXPANDED_BYTES;
    private int remainingPackets = MAX_PACKETS;

    private PacketDecoder() {
    }

    public static List<Packet> decode(byte[] message) throws PacketDecodeException {
        return decodeMeasured(message).packets();
    }

    /**
     * Validated packets and the cumulative expansion budget used, including nested envelopes.
     *
     * @author Simon Tian
     */
    public record DecodedMessage(List<Packet> packets, int expandedBytes) {
        public DecodedMessage {
            packets = List.copyOf(packets);
        }
    }

    public static DecodedMessage decodeMeasured(byte[] message) throws PacketDecodeException {
        if (message.length == 0 || message.length > MAX_MESSAGE_BYTES) {
            throw new PacketDecodeException("Invalid WebSocket message size");
        }
        var decoder = new PacketDecoder();
        decoder.unpack(message, 0);
        return new DecodedMessage(decoder.packets, MAX_EXPANDED_BYTES - decoder.remainingBytes);
    }

    private void unpack(byte[] bytes, int depth) throws PacketDecodeException {
        var input = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        while (input.hasRemaining()) {
            if (remainingPackets-- == 0) {
                throw new PacketDecodeException("Packet count exceeds limit");
            }
            int start = input.position();
            int available = input.remaining();
            if (available < Packet.HEADER_BYTES) {
                throw new PacketDecodeException("Truncated packet header");
            }
            int size = input.getInt();
            int header = Short.toUnsignedInt(input.getShort());
            var version = PacketVersion.fromCode(Short.toUnsignedInt(input.getShort()));
            int operation = input.getInt();
            int sequence = input.getInt();
            if (header < Packet.HEADER_BYTES || size < header || size > available) {
                throw new PacketDecodeException("Invalid packet or header length");
            }

            // Skip optional header extensions and confine the codec to this packet.
            int offset = start + header;
            int length = size - header;
            input.position(start + size);
            switch (version) {
                case NORMAL, CONTROL ->
                        packets.add(new Packet(operation, version, sequence, ByteBuffer.wrap(bytes, offset, length)));
                case ZLIB, BROTLI -> {
                    if (depth >= MAX_DEPTH) {
                        throw new PacketDecodeException("Compression nesting exceeds limit");
                    }
                    var source = new ByteArrayInputStream(bytes, offset, length);
                    unpack(expand(source, version), depth + 1);
                }
            }
        }
    }

    private byte[] expand(ByteArrayInputStream source, PacketVersion version) throws PacketDecodeException {
        Inflater inflater = version == PacketVersion.ZLIB ? new Inflater() : null;
        try (InputStream stream = inflater == null
                ? new BrotliInputStream(source) : new InflaterInputStream(source, inflater)) {
            // Probe one extra byte to distinguish exact exhaustion from an oversized expansion.
            byte[] expanded = stream.readNBytes(remainingBytes + 1);
            if (expanded.length == 0 || expanded.length > remainingBytes) {
                throw new PacketDecodeException("Empty or oversized expansion");
            }
            if (inflater != null && (!inflater.finished() || inflater.getRemaining() != 0 || source.available() != 0)) {
                throw new PacketDecodeException("Incomplete or trailing zlib data");
            }
            remainingBytes -= expanded.length;
            return expanded;
        } catch (PacketDecodeException invalid) {
            throw invalid;
        } catch (IOException | RuntimeException failure) {
            throw new PacketDecodeException("Invalid " + version + " stream", failure);
        } finally {
            if (inflater != null) {
                inflater.end();
            }
        }
    }
}
