package com.r7trztrz.roachopia.tools.login;

import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.live.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Per-connection display buffer. Defer formatting and UI work to the FX thread.
 *
 * @author Simon Tian
 */
final class LiveFeed implements LiveClientListener {
    static final int HISTORY = 200;
    private static final int CAPACITY = 1000;
    private static final int BATCH = 50;
    private final ArrayDeque<LiveEvent> pending = new ArrayDeque<>();
    private long messages, identified, gifts, dropped;
    private boolean closed;
    private final Consumer<LiveFeed> started;
    volatile LiveConnectionException.Reason failure;

    LiveFeed() { this(ignored -> {}); }
    LiveFeed(Consumer<LiveFeed> started) { this.started = started; }

    @Override public void onStateChanged(UUID id, ConnectionState state) {
        // Reset the display only when a new logical room actually starts.
        if (state == ConnectionState.CONNECTING) started.accept(this);
    }

    @Override public void onRoomStatus(UUID id, String room, LiveRoomStatus status) {
        // Room status and connection statistics are read together.
    }

    @Override public void onFailure(UUID id, LiveConnectionException.Reason reason) { failure = reason; }

    @Override public synchronized void onEvent(UUID id, LiveEvent event) {
        if (closed) return;
        if (event instanceof DanmakuEvent) {
            messages++;
            if (event.metadata().user().id().isPresent()) identified++;
        } else if (event instanceof GiftEvent) gifts++;
        if (pending.size() == CAPACITY) {
            pending.removeFirst();
            dropped++;
        }
        pending.addLast(event);
    }

    synchronized List<LiveEvent> drain() {
        var batch = new ArrayList<LiveEvent>(BATCH);
        while (!pending.isEmpty() && batch.size() < BATCH) batch.add(pending.removeFirst());
        return batch;
    }

    synchronized Counts counts() { return new Counts(messages, identified, gifts, dropped, pending.size()); }
    synchronized void clear() { pending.clear(); }
    synchronized void close() { closed = true; pending.clear(); }

    /**
     * Clearing or pausing the display does not reset lifetime totals.
     *
     * @author Simon Tian
     */
    record Counts(long messages, long identified, long gifts, long dropped, int pending) {}
}
