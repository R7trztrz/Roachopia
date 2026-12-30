package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.protocol.PacketDecoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.protocol.PacketOperation;
import com.r7trztrz.roachopia.bilibili.protocol.PacketVersion;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.PROTOCOL;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Ensures ambiguous server replies cannot grant membership or leak response bodies.
 *
 * @author Simon Tian
 */
class RoomHandshakeTest {
    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{}", "{\"code\":\"0\"}", "{\"code\":0.0}",
            "{\"code\":4294967296}", "{\"code\":0,\"code\":1}", "{\"code\":0} {}", "private-text"})
    void rejectsMalformedAcknowledgements(String body) throws Exception {
        var bytes = PacketEncoder.encode(PacketOperation.AUTH_REPLY, PacketVersion.CONTROL, body.getBytes(UTF_8));
        var reply = PacketDecoder.decode(bytes).get(0);
        var failure = assertThrows(LiveConnectionException.class, () -> RoomHandshake.verify(reply));
        assertEquals(PROTOCOL, failure.reason());
        assertNull(failure.getCause());
    }
}
