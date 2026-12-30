package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Opt-in anonymous HTTP smoke test. Never opens a WebSocket or prints credentials.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.test.initializeRoom", matches = "[1-9][0-9]{0,18}")
class ConnectionInitializationLiveTest implements LiveClientListener {
    private final List<ConnectionPhase> phases = new CopyOnWriteArrayList<>();

    @Test
    void preparesPlanWithoutJoining() throws Exception {
        String room = System.getProperty("roachopia.test.initializeRoom");
        var request = new LiveConnectionRequest(room, LiveConnectionRequest.Mode.ANONYMOUS);
        var session = new LiveSession(LivePlatform.BILIBILI, this);
        try (var initializer = ConnectionInitializer.anonymous()) {
            var plan = initializer.start(request, session.start(), 0).result()
                    .toCompletableFuture().get(35, TimeUnit.SECONDS);
            assertEquals(Long.parseLong(room), plan.room().requestedRoomId());
            assertEquals(plan.room().roomId(), plan.channel().roomId());
            assertFalse(plan.channel().token().isBlank());
            assertEquals(plan.channel().endpoints().get(0), plan.endpoint());
            assertEquals(List.of(ConnectionPhase.RESOLVING_ROOM, ConnectionPhase.PREPARING_CHANNEL), phases);
            assertEquals(ConnectionState.CONNECTING, session.state());
            assertFalse(session.firstJoin().toCompletableFuture().isDone());
            System.out.printf("INITIALIZED room=%d status=%s endpoints=%d%n",
                    plan.room().roomId(), plan.room().status(), plan.channel().endpoints().size());
        }
    }

    @Override
    public void onPhaseChanged(UUID id, ConnectionPhase phase) {
        phases.add(phase);
    }

    @Override
    public void onStateChanged(UUID id, ConnectionState state) {}

    @Override
    public void onRoomStatus(UUID id, String room, LiveRoomStatus status) {}

    @Override
    public void onEvent(UUID id, LiveEvent event) {}

    @Override
    public void onFailure(UUID id, LiveConnectionException.Reason reason) {}
}
