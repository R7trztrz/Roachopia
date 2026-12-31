package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.live.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Observes public lifecycle metadata only, without retaining event payloads.
 *
 * @author Simon Tian
 */
final class JoinProbe implements LiveClientListener {
    final List<ConnectionPhase> phases = new CopyOnWriteArrayList<>();
    final CompletableFuture<LiveConnectionException.Reason> failure =
            new CompletableFuture<>();
    final BlockingQueue<ReconnectInfo> retries = new LinkedBlockingQueue<>();
    final List<ConnectionState> states = new CopyOnWriteArrayList<>();
    final List<UUID> sessions = new CopyOnWriteArrayList<>();
    private final boolean reportRoom;
    volatile long syncs;
    volatile long transitions;
    volatile LiveRoomStatus lastStatus;
    volatile boolean exhausted;
    volatile String resolvedRoom;
    volatile long gifts;
    volatile long boxes;
    volatile long superChats;
    volatile long guards;
    volatile long interactive;
    volatile java.math.BigInteger interactiveGold = java.math.BigInteger.ZERO;
    volatile java.math.BigInteger guardGold = java.math.BigInteger.ZERO;
    volatile java.math.BigInteger superChatGold = java.math.BigInteger.ZERO;
    volatile java.math.BigInteger boxGold = java.math.BigInteger.ZERO;
    volatile java.math.BigInteger gold = java.math.BigInteger.ZERO;
    volatile long chats;
    volatile long anonymous;
    volatile boolean invalidDelivery;

    JoinProbe() {
        this(false);
    }

    JoinProbe(boolean reportRoom) {
        this.reportRoom = reportRoom;
    }

    @Override
    public void onPhaseChanged(UUID id, ConnectionPhase phase) {
        phases.add(phase);
    }

    @Override
    public void onStateChanged(UUID id, ConnectionState state) {
        sessions.add(id);
        states.add(state);
    }

    @Override
    public void onReconnectScheduled(UUID id, ReconnectInfo info) {
        retries.add(info);
    }

    @Override
    public void onFailure(UUID id, LiveConnectionException.Reason reason, boolean retriesExhausted) {
        exhausted = retriesExhausted;
        onFailure(id, reason);
    }

    @Override
    public void onRoomStatus(UUID id, String room, LiveRoomStatus status) {
        resolvedRoom = room;
    }

    @Override
    public void onRoomStatus(UUID id, String room, LiveRoomStatus status, RoomStatusSource source) {
        onRoomStatus(id, room, status);
        if (source == RoomStatusSource.INITIAL_SYNC) syncs++;
        else transitions++;
        lastStatus = status;
        if (reportRoom) System.out.printf("LIVE_ROOM source=%s status=%s%n", source, status);
    }

    java.math.BigInteger totalGold() {
        return gold.add(boxGold).add(superChatGold).add(guardGold).add(interactiveGold);
    }

    @Override
    public void onEvent(UUID id, LiveEvent event) {
        if (event instanceof GiftEvent gift) {
            var value = java.math.BigInteger.valueOf(gift.interactionValue());
            if (gift.kind() == com.r7trztrz.roachopia.core.interaction.event.GiftKind.GUARD) {
                guards++;
                guardGold = guardGold.add(value);
            } else if (gift.kind() == com.r7trztrz.roachopia.core.interaction.event.GiftKind.INTERACTIVE) {
                interactive++;
                interactiveGold = interactiveGold.add(value);
            } else if (gift.superChat().isPresent()) {
                superChats++;
                superChatGold = superChatGold.add(value);
            } else if (gift.blindBox().isPresent()) {
                boxes++;
                boxGold = boxGold.add(value);
            } else {
                gifts++;
                gold = gold.add(value);
            }
            if (!id.equals(sessions.get(0)) || !gift.metadata().roomId().equals(resolvedRoom)) invalidDelivery = true;
        }
        if (event instanceof DanmakuEvent chat) {
            chats++;
            if (chat.metadata().user().isAnonymous()) anonymous++;
            if (!id.equals(sessions.get(0)) || !chat.metadata().roomId().equals(resolvedRoom)
                    || chat.content().isBlank()) invalidDelivery = true;
        }
    }

    @Override
    public void onFailure(UUID id, LiveConnectionException.Reason reason) {
        failure.complete(reason);
    }
}
