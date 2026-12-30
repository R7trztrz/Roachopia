package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.BilibiliLiveClient;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.ExecutionException;

import static com.r7trztrz.roachopia.core.live.ConnectionState.*;
import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.LOGIN_REQUIRED;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the public client contract offline using requests that cannot access
 * the network without an authenticated session.
 *
 * @author Simon Tian
 */
@Timeout(10)
class BilibiliLiveClientTest {
    private static final LiveConnectionRequest LOGIN =
            new LiveConnectionRequest("42", LiveConnectionRequest.Mode.AUTHENTICATED);

    private LiveDiagnostics read(LiveClient client) throws Exception {
        return client.diagnostics().toCompletableFuture().get(3, SECONDS);
    }

    @Test
    void idleAndClosedClientsExposeSafeSnapshots() throws Exception {
        LiveClient client = new BilibiliLiveClient();
        try (client) {
            assertEquals(LivePlatform.BILIBILI, client.platform());
            var idle = read(client);
            assertEquals(DISCONNECTED, idle.state());
            assertTrue(idle.sessionId().isEmpty());
            assertTrue(idle.phase().isEmpty());
            assertEquals(LiveDiagnostics.Traffic.EMPTY, idle.traffic());
            assertFalse(client.retryNow().toCompletableFuture().get());
        }
        client.close();
        assertEquals(DISCONNECTED, read(client).state());
        assertThrows(ExecutionException.class, () -> client.connect(LOGIN, new JoinProbe()).toCompletableFuture().get());
    }

    @Test
    void preservesLastSessionUntilExplicitReplacementWithoutGuestFallback() throws Exception {
        LiveClient client = new BilibiliLiveClient();
        LiveDiagnostics ended;
        try (client) {
            var probe = new JoinProbe();
            var failure = assertThrows(ExecutionException.class, () -> client.connect(LOGIN, probe).toCompletableFuture().get());
            assertEquals(LOGIN_REQUIRED, assertInstanceOf(LiveConnectionException.class, failure.getCause()).reason());
            var first = read(client);
            assertEquals(FAILED, first.state());
            assertEquals(probe.sessions.get(0), first.sessionId().orElseThrow());
            assertEquals(LOGIN_REQUIRED, first.lastFailure().orElseThrow());
            assertTrue(first.roomId().isEmpty());
            assertFalse(first.retriesExhausted());
            client.disconnect().toCompletableFuture().get();
            assertEquals(first.sessionId(), read(client).sessionId());
            assertEquals(FAILED, first.state());
            assertThrows(ExecutionException.class, () -> client.connect(LOGIN, new JoinProbe()).toCompletableFuture().get());
            assertNotEquals(first.sessionId(), read(client).sessionId());
            client.disconnect().toCompletableFuture().get();
            ended = read(client);
        }
        assertEquals(ended, read(client));
    }
}
