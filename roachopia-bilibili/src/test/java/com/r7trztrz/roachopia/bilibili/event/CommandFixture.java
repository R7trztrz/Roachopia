package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.live.*;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Routes synthetic packets through a real acknowledged attempt.
 *
 * @author Simon Tian
 */
final class CommandFixture implements LiveClientListener {
    private final Consumer<LiveEvent> listener;

    CommandFixture(Consumer<LiveEvent> listener) {
        this.listener = listener;
    }

    static Consumer<BilibiliCommand> join(CommandDispatcher dispatcher, Consumer<LiveEvent> listener) {
        var attempt = new LiveSession(LivePlatform.BILIBILI, new CommandFixture(listener)).start();
        attempt.acknowledged("42", LiveRoomStatus.LIVE);
        return dispatcher.bind(attempt);
    }

    @Override public void onStateChanged(UUID id, ConnectionState state) {}
    @Override public void onRoomStatus(UUID id, String room, LiveRoomStatus status) {}
    @Override public void onEvent(UUID id, LiveEvent event) { listener.accept(event); }
    @Override public void onFailure(UUID id, LiveConnectionException.Reason reason) {
        throw new AssertionError(reason);
    }
}
