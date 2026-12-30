package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.live.ConnectionState;
import com.r7trztrz.roachopia.core.live.LiveConnectionRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Opt-in smoke test for the coordinator. Disconnect after acknowledgement.
 * Forced network faults belong exclusively to loopback tests.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.test.coordinatorRoom", matches = "[1-9][0-9]{0,18}")
class CoordinatorLiveTest {
    @Test
    void joinsAndReleasesSession() throws Exception {
        String room = System.getProperty("roachopia.test.coordinatorRoom");
        var probe = new JoinProbe();
        var request = new LiveConnectionRequest(room, LiveConnectionRequest.Mode.ANONYMOUS);
        var owner = ConnectionCoordinator.anonymous();
        try (owner) {
            owner.connect(request, probe).toCompletableFuture().get(60, SECONDS);
            assertEquals(ConnectionState.CONNECTED, owner.state());
            assertNotNull(probe.resolvedRoom);
            owner.disconnect().toCompletableFuture().get(5, SECONDS);
            assertEquals(ConnectionState.DISCONNECTED, owner.state());
            System.out.printf("SESSION requested=%s canonical=%s retries=%d state=%s%n",
                    room, probe.resolvedRoom, owner.totalRetries(), owner.state());
        } finally {
            owner.disconnect().toCompletableFuture().get(5, SECONDS);
        }
    }
}
