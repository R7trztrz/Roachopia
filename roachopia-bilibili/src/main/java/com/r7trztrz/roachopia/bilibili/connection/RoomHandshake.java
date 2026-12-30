package com.r7trztrz.roachopia.bilibili.connection;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.bilibili.protocol.Packet;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketOperation;
import com.r7trztrz.roachopia.bilibili.protocol.PacketVersion;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;

import java.io.IOException;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;

/**
 * Encodes the guest join and validates the server acknowledgement. Keep both
 * the request body and raw replies inside the adapter, including on errors.
 *
 * @author Simon Tian
 */
final class RoomHandshake {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private RoomHandshake() {}

    static byte[] anonymous(ConnectionPlan plan) {
        var body = JSON.createObjectNode()
                .put("roomid", plan.room().roomId())
                .put("uid", 0)
                .put("protover", PacketVersion.BROTLI.code())
                .put("platform", "web")
                .put("type", 2)
                .put("key", plan.channel().token());
        try {
            return PacketEncoder.encode(PacketOperation.AUTH, PacketVersion.CONTROL, JSON.writeValueAsBytes(body));
        } catch (IOException invalid) {
            throw new LiveConnectionException(PROTOCOL);
        }
    }

    static void verify(Packet packet) {
        if (packet.operation() != PacketOperation.AUTH_REPLY) throw new LiveConnectionException(PROTOCOL);
        var body = packet.body();
        byte[] bytes = new byte[body.remaining()];
        body.get(bytes);
        try {
            var code = JSON.readTree(bytes).path("code");
            if (!code.isIntegralNumber() || !code.canConvertToInt()) {
                throw new LiveConnectionException(PROTOCOL);
            }
            if (code.intValue() != 0) throw new LiveConnectionException(ACCESS_DENIED);
        } catch (IOException invalid) {
            throw new LiveConnectionException(PROTOCOL);
        }
    }
}
