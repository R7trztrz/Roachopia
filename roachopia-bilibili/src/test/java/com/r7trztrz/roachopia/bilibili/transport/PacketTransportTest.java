package com.r7trztrz.roachopia.bilibili.transport;

import com.r7trztrz.roachopia.bilibili.event.BilibiliCommand;
import com.r7trztrz.roachopia.bilibili.protocol.Packet;
import com.r7trztrz.roachopia.bilibili.protocol.PacketEncoder;
import com.r7trztrz.roachopia.bilibili.session.PacketDispatcher;
import com.r7trztrz.roachopia.bilibili.session.PacketListener;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.net.http.HttpClient;
import java.util.Base64;
import java.util.concurrent.*;
import java.util.zip.DeflaterOutputStream;

import static com.r7trztrz.roachopia.bilibili.protocol.PacketOperation.*;
import static com.r7trztrz.roachopia.bilibili.protocol.PacketVersion.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Drives the production receiver and decoder through a local socket with synthetic
 * acknowledgements. No real room authentication is performed.
 *
 * @author Simon Tian
 */
@Timeout(15)
class PacketTransportTest implements PacketListener {
    private final LoopbackSocketServer server = new LoopbackSocketServer();
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final ExecutorService serial = Executors.newSingleThreadExecutor();
    private final PacketDispatcher packets = new PacketDispatcher(network, serial, this);
    private final WebSocketTransport transport = new WebSocketTransport(HttpClient.newHttpClient(), serial, packets);
    private final BlockingQueue<Object> events = new LinkedBlockingQueue<>();
    private boolean joined;

    @AfterEach
    void stop() throws Exception {
        try {
            serial.submit(transport::close).get(5, SECONDS);
            server.stop(1000);
        } finally {
            network.shutdownNow();
            serial.shutdownNow();
        }
    }

    @Test
    void recoversFromCorruptionRoutesCompressedBatchAndStopsAtThirdConsecutiveError() throws Exception {
        server.start();
        var uri = server.ready.get(5, SECONDS);
        serial.submit(() -> transport.open(uri)).get(5, SECONDS);
        var peer = server.peer.get(5, SECONDS);
        assertEquals("open", events.poll(5, SECONDS));

        var compressed = new ByteArrayOutputStream();
        try (var zip = new DeflaterOutputStream(compressed)) {
            zip.write(PacketEncoder.encode(MESSAGE, NORMAL, new byte[0]));
            zip.write(PacketEncoder.encode(AUTH_REPLY, CONTROL, new byte[0]));
            zip.write(PacketEncoder.encode(HEARTBEAT_REPLY, CONTROL, new byte[4]));
            zip.write(PacketEncoder.encode(MESSAGE, BROTLI,
                    Base64.getDecoder().decode("iwiAAAAAEgAQAAAAAAAFAAAAAXt9Aw==")));
        }
        peer.send(new byte[]{1});
        peer.send(PacketEncoder.encode(MESSAGE, ZLIB, compressed.toByteArray()));
        assertEquals(AUTH_REPLY, events.poll(5, SECONDS));
        assertEquals(HEARTBEAT_REPLY, events.poll(5, SECONDS));
        assertEquals(BilibiliCommand.Type.MALFORMED, events.poll(5, SECONDS));
        for (int i = 0; i < 3; i++) peer.send(new byte[]{1});
        assertEquals(Reason.PROTOCOL, events.poll(5, SECONDS));
        server.disconnected.get(5, SECONDS);
        assertEquals(4L, serial.submit(packets::decodeFailures).get(5, SECONDS));
        assertEquals(4L, serial.submit(packets::decodedPackets).get(5, SECONDS));
        assertTrue(events.isEmpty());
    }

    @Override
    public void onOpen() {
        events.add("open");
    }

    @Override
    public boolean isJoined() {
        return joined;
    }

    @Override
    public void onAuthReply(Packet packet) {
        joined = true;
        events.add(packet.operation());
    }

    @Override
    public void onHeartbeatReply(Packet packet) {
        events.add(packet.operation());
    }

    @Override
    public void onBusinessMessage(BilibiliCommand command) {
        events.add(command.type());
    }

    @Override
    public void onClosed(int statusCode) {
        events.add(statusCode);
    }

    @Override
    public void onFailure(Reason reason) {
        events.add(reason);
    }
}
