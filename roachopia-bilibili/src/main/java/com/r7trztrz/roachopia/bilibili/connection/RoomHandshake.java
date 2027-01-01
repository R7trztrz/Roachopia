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
 * Encodes the selected identity and validates the server acknowledgement. Keep both
 * the request body and raw replies inside the adapter, including on errors.
 *
 * @author Simon Tian
 */
public final class RoomHandshake {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private RoomHandshake() {}

    static byte[] anonymous(ConnectionPlan plan) {
        if (!(plan.identity() instanceof JoinIdentity.Anonymous)) throw new LiveConnectionException(LOGIN_REQUIRED);
        return encode(plan, 0, "");
    }

    public static byte[] authenticated(ConnectionPlan plan, String device) {
        if (!(plan.identity() instanceof JoinIdentity.Authenticated account)) {
            throw new LiveConnectionException(LOGIN_REQUIRED);
        }
        return encode(plan, Long.parseLong(account.snapshot().userId()), device);
    }

    private static byte[] encode(ConnectionPlan plan, long uid, String device) {
        var body = JSON.createObjectNode()
                .put("roomid", plan.room().roomId())
                .put("uid", uid)
                .put("protover", PacketVersion.BROTLI.code())
                .put("platform", "web")
                .put("type", 2)
                .put("key", plan.channel().token());
        if (!device.isBlank()) body.put("buvid", device);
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
