package com.r7trztrz.roachopia.core.live;

import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;

import static com.r7trztrz.roachopia.core.live.ConnectionState.*;
import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;
import static com.r7trztrz.roachopia.core.live.LiveRoomStatus.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the live adapter contract without network, UI, timers or account state.
 *
 * @author Simon Tian
 */
class LiveSessionTest implements LiveClientListener {
    private final List<UUID> ids = new ArrayList<>();
    private final List<ConnectionState> states = new ArrayList<>();
    private final List<LiveRoomStatus> rooms = new ArrayList<>();
    private final List<LiveEvent> events = new ArrayList<>();
    private final List<Reason> failures = new ArrayList<>();
    private final LiveSession session = new LiveSession(LivePlatform.BILIBILI, this);

    @Override
    public void onStateChanged(UUID sessionId, ConnectionState state) {
        ids.add(sessionId);
        states.add(state);
    }

    @Override
    public void onRoomStatus(UUID sessionId, String roomId, LiveRoomStatus status) {
        ids.add(sessionId);
        assertEquals("42", roomId);
        rooms.add(status);
    }

    @Override
    public void onEvent(UUID sessionId, LiveEvent event) {
        ids.add(sessionId);
        events.add(event);
    }

    @Override
    public void onFailure(UUID sessionId, Reason reason) {
        ids.add(sessionId);
        failures.add(reason);
    }

    private static DanmakuEvent chat(LivePlatform platform, String room) {
        var metadata = new LiveEventMetadata(platform, room, Optional.empty(), LiveUser.anonymous(),
                Instant.EPOCH, Instant.EPOCH);
        return new DanmakuEvent(metadata, "hello");
    }

    @Test
    void requestValidatesRoomWithoutAssumingNumericPlatformIds() {
        var mode = LiveConnectionRequest.Mode.AUTHENTICATED;
        assertEquals("room-a", new LiveConnectionRequest(" room-a ", mode).roomId());
        assertThrows(IllegalArgumentException.class, () -> new LiveConnectionRequest("  ", mode));
        assertThrows(NullPointerException.class, () -> new LiveConnectionRequest("42", null));
    }

    @Test
    void acknowledgementCompletesJoinEvenWhenOffline() {
        assertEquals(DISCONNECTED, session.state());
        var joined = session.firstJoin().toCompletableFuture();
        var attempt = session.start();
        assertFalse(joined.isDone());
        assertThrows(IllegalStateException.class, session::start);
        attempt.acknowledged("42", OFFLINE);
        assertTrue(joined.isDone());
        assertFalse(joined.isCompletedExceptionally());
        attempt.acknowledged("42", UNKNOWN);
        attempt.updateRoomStatus(LIVE);
        attempt.updateRoomStatus(LIVE);
        attempt.updateRoomStatus(REPLAY);
        attempt.updateRoomStatus(OFFLINE);
        assertEquals(List.of(OFFLINE, LIVE, REPLAY, OFFLINE), rooms);
        assertEquals(List.of(CONNECTING, CONNECTED), states);
    }

    @Test
    void onlyAcceptsEventsFromTheAcknowledgedPlatformAndRoom() {
        var attempt = session.start();
        var valid = chat(LivePlatform.BILIBILI, "42");
        attempt.accept(valid);
        attempt.acknowledged("42", LIVE);
        attempt.accept(chat(LivePlatform.SIMULATOR, "42"));
        attempt.accept(chat(LivePlatform.BILIBILI, "43"));
        attempt.accept(valid);
        assertEquals(List.of(valid), events);
    }

    @Test
    void retryBeforeFirstJoinKeepsTheFuturePending() {
        var joined = session.firstJoin().toCompletableFuture();
        var first = session.start();
        var retry = first.retry().orElseThrow();
        first.acknowledged("42", LIVE);
        first.fail(Reason.TIMEOUT);
        assertFalse(joined.isDone());
        retry.acknowledged("42", LIVE);
        assertTrue(joined.isDone());
        assertEquals(List.of(CONNECTING, RECONNECTING, CONNECTED), states);
        assertTrue(failures.isEmpty());
    }

    @Test
    void reconnectedSessionIgnoresAllObsoleteTransportNotifications() {
        var old = session.start();
        old.acknowledged("42", LIVE);
        assertTrue(old.isJoined());
        var next = old.retry().orElseThrow();
        assertFalse(old.isJoined());
        assertFalse(next.isJoined());
        next.acknowledged("42", OFFLINE);
        assertTrue(next.isJoined());
        assertFalse(old.isJoined());
        old.updateRoomStatus(REPLAY);
        old.accept(chat(LivePlatform.BILIBILI, "42"));
        old.fail(Reason.NETWORK);
        assertTrue(old.retry().isEmpty());
        assertEquals(CONNECTED, session.state());
        assertEquals(List.of(LIVE, OFFLINE), rooms);
        assertTrue(events.isEmpty());
        assertTrue(failures.isEmpty());
        assertEquals(1, ids.stream().distinct().count());
    }

    @Test
    void redirectToDifferentRoomFailsWithoutChangingTheOriginalJoinResult() {
        var old = session.start();
        old.acknowledged("42", LIVE);
        var next = old.retry().orElseThrow();
        next.acknowledged("43", LIVE);
        assertEquals(FAILED, session.state());
        assertEquals(List.of(Reason.PROTOCOL), failures);
        assertFalse(session.firstJoin().toCompletableFuture().isCompletedExceptionally());
    }

    @Test
    void terminalRefusalFailsOnceAndCannotBeRevived() {
        var attempt = session.start();
        attempt.fail(Reason.ACCESS_DENIED);
        attempt.fail(Reason.NETWORK);
        attempt.acknowledged("42", LIVE);
        var future = session.firstJoin().toCompletableFuture();
        var failure = assertThrows(CompletionException.class, future::join);
        assertEquals(Reason.ACCESS_DENIED, assertInstanceOf(LiveConnectionException.class, failure.getCause()).reason());
        assertEquals(List.of(Reason.ACCESS_DENIED), failures);
        assertEquals(List.of(CONNECTING, FAILED), states);
    }

    @Test
    void cancellationInvalidatesCallbacksBeforeCleanup() {
        var attempt = session.start();
        session.beginDisconnect();
        session.beginDisconnect();
        attempt.acknowledged("42", LIVE);
        attempt.fail(Reason.TIMEOUT);
        session.disconnected();
        session.disconnected();
        var future = session.firstJoin().toCompletableFuture();
        assertInstanceOf(CancellationException.class, assertThrows(CompletionException.class, future::join).getCause());
        assertEquals(List.of(CONNECTING, DISCONNECTING, DISCONNECTED), states);
        assertThrows(IllegalStateException.class, session::start);
        var next = new LiveSession(LivePlatform.BILIBILI, this);
        next.start().acknowledged("42", LIVE);
        assertEquals(2, ids.stream().distinct().count());
    }
}
