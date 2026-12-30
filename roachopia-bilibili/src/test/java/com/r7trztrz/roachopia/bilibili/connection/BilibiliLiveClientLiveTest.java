package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.BilibiliLiveClient;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static com.r7trztrz.roachopia.core.live.ConnectionState.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Opt-in anonymous acceptance test through the platform-neutral client only.
 * Print public room metadata and aggregate counters, never individual events.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.test.clientRoom", matches = "[1-9][0-9]{0,18}")
class BilibiliLiveClientLiveTest {
    @Test
    void collectsDiagnosticsFromPublicClient() throws Exception {
        var request = new LiveConnectionRequest(System.getProperty("roachopia.test.clientRoom"),
                LiveConnectionRequest.Mode.ANONYMOUS);
        int seconds = Integer.getInteger("roachopia.test.observeSeconds", 10);
        assertTrue(seconds >= 0 && seconds <= 120);
        var probe = new JoinProbe();
        try (LiveClient client = new BilibiliLiveClient()) {
            client.connect(request, probe).toCompletableFuture().get(60, SECONDS);
            var initial = client.diagnostics().toCompletableFuture().get(5, SECONDS);
            long receivedAtJoin = initial.traffic().receivedMessages();
            SECONDS.sleep(seconds);
            var sample = client.diagnostics().toCompletableFuture().get(5, SECONDS);
            assertEquals(CONNECTED, sample.state());
            assertEquals(probe.resolvedRoom, sample.roomId().orElseThrow());
            assertEquals(probe.sessions.get(0), sample.sessionId().orElseThrow());
            assertTrue(sample.phase().isEmpty());
            var traffic = sample.traffic();
            assertEquals(initial.sessionId(), sample.sessionId());
            assertEquals(receivedAtJoin, initial.traffic().receivedMessages());
            assertTrue(traffic.receivedMessages() >= receivedAtJoin);
            assertTrue(traffic.decodedPackets() >= 1);
            if (seconds >= 35 && sample.totalRetries() == initial.totalRetries()) {
                assertTrue(traffic.heartbeatReplies() >= 2);
            }
            if (seconds >= 10) {
                assertTrue(traffic.heartbeatReplies() > 0);
                assertTrue(sample.sinceHeartbeatReply().isPresent());
            }
            System.out.printf("LIVE_SAMPLE room=%s status=%s connected=%ds retries=%d %s%n",
                    sample.roomId().orElseThrow(), sample.roomStatus().orElseThrow(),
                    sample.connectedFor().toSeconds(), sample.totalRetries(), traffic);
            client.disconnect().toCompletableFuture().get(5, SECONDS);
            var end = client.diagnostics().toCompletableFuture().get(5, SECONDS);
            assertEquals(DISCONNECTED, end.state());
            assertEquals(sample.sessionId(), end.sessionId());
            assertTrue(end.traffic().receivedBytes() >= traffic.receivedBytes());
        }
    }
}
