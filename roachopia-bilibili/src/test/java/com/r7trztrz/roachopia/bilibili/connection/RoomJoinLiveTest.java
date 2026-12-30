package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.http.HttpClient;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static com.r7trztrz.roachopia.core.live.ConnectionPhase.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Explicitly opted-in anonymous join with a short, bounded observation window.
 * Prints aggregate sizes and public room metadata only.
 *
 * @author Simon Tian
 */
@EnabledIfSystemProperty(named = "roachopia.test.joinRoom", matches = "[1-9][0-9]{0,18}")
class RoomJoinLiveTest {
    @Test
    void joinsOnceAndDisconnects() throws Exception {
        String id = System.getProperty("roachopia.test.joinRoom");
        int seconds = Integer.getInteger("roachopia.test.observeSeconds", 0);
        assertTrue(seconds >= 0 && seconds <= 120);
        var probe = new JoinProbe();
        var session = new LiveSession(LivePlatform.BILIBILI, probe);
        var request = new LiveConnectionRequest(id, LiveConnectionRequest.Mode.ANONYMOUS);
        try (var owner = ConnectionInitializer.anonymous()) {
            var attempt = CompletableFuture.supplyAsync(session::start, owner::dispatch).get(5, TimeUnit.SECONDS);
            var plan = owner.start(request, attempt, 0).result().toCompletableFuture().get(35, TimeUnit.SECONDS);
            var connection = owner.connection(attempt, HttpClient.newHttpClient());
            try {
                CompletableFuture.runAsync(() -> connection.open(plan), owner::dispatch).get(5, TimeUnit.SECONDS);
                session.firstJoin().toCompletableFuture().get(25, TimeUnit.SECONDS);
                assertEquals(List.of(RESOLVING_ROOM, PREPARING_CHANNEL, OPENING_SOCKET, WAITING_FOR_ACK), probe.phases);
                assertEquals(Long.toString(plan.room().roomId()), probe.resolvedRoom);
                assertEquals(ConnectionState.CONNECTED, session.state());
                System.out.printf("JOINED requested=%s canonical=%s status=%s%n", id, probe.resolvedRoom, plan.room().status());
                TimeUnit.SECONDS.sleep(seconds);
                CompletableFuture.runAsync(() -> {
                    assertEquals(ConnectionState.CONNECTED, session.state());
                    if (seconds >= 60) {
                        assertTrue(connection.heartbeatsSent() >= 3);
                        assertTrue(connection.heartbeatReplies() >= 2);
                    }
                }, owner::dispatch).get(5, TimeUnit.SECONDS);
            } finally {
                CompletableFuture.runAsync(() -> {
                    session.beginDisconnect();
                    connection.close();
                    session.disconnected();
                    System.out.printf("HEARTBEATS sent=%d replies=%d%n",
                            connection.heartbeatsSent(), connection.heartbeatReplies());
                    System.out.printf("SAMPLE requestedSeconds=%d businessPackets=%d peakWire=%d peakExpanded=%d decodeFailures=%d%n",
                            seconds, connection.businessPackets(), connection.peakMessageBytes(),
                            connection.peakExpandedBytes(), connection.decodeFailures());
                }, owner::dispatch).get(5, TimeUnit.SECONDS);
            }
            assertEquals(ConnectionState.DISCONNECTED, session.state());
        }
    }
}
