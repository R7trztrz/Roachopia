package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.auth.room.SessionIdentitySnapshot;
import com.r7trztrz.roachopia.bilibili.room.ChannelInfo;
import com.r7trztrz.roachopia.bilibili.room.LoopbackRooms;
import com.r7trztrz.roachopia.bilibili.room.RoomInfo;
import com.r7trztrz.roachopia.core.live.LiveConnectionException;
import com.r7trztrz.roachopia.core.live.LiveRoomStatus;

import java.time.Duration;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason.*;

/**
 * Deterministic identity and channel for dispatcher and loopback socket tests.
 *
 * @author Simon Tian
 */
final class FixtureRoomAccess implements AuthenticatedRoomAccess {
    final SessionIdentitySnapshot identity = new SessionIdentitySnapshot(UUID.randomUUID(), "99");
    final CompletableFuture<SessionIdentitySnapshot> validation = new CompletableFuture<>();
    final AtomicInteger lookups = new AtomicInteger();
    volatile boolean expired;
    final AtomicInteger checks = new AtomicInteger();
    final CompletableFuture<Void> recovery = new CompletableFuture<>();

    @Override public CompletionStage<Void> revalidate() {
        checks.incrementAndGet();
        return recovery;
    }

    @Override public CompletionStage<SessionIdentitySnapshot> requireIdentity() { return validation; }

    @Override public void authorize(SessionIdentitySnapshot account, RoomInfo room) {
        if (expired || !account.equals(identity)) throw new LiveConnectionException(LOGIN_EXPIRED);
        if (room.ownerUid().orElse(0) != 99) throw new LiveConnectionException(ROOM_NOT_OWNED);
    }

    @Override public ChannelInfo resolveChannel(SessionIdentitySnapshot account, RoomInfo room,
                                                Supplier<Duration> remaining) {
        remaining.get();
        lookups.incrementAndGet();
        return LoopbackRooms.plan().channel();
    }

    ConnectionPlan plan() {
        var fixture = LoopbackRooms.plan();
        var room = new RoomInfo(7, 42, LiveRoomStatus.OFFLINE, OptionalLong.of(99));
        return new ConnectionPlan(room, fixture.channel(), fixture.endpoint(), new JoinIdentity.Authenticated(identity));
    }

    @Override public byte[] joinPacket(ConnectionPlan plan) {
        authorize(((JoinIdentity.Authenticated) plan.identity()).snapshot(), plan.room());
        return RoomHandshake.authenticated(plan, "synthetic-device");
    }
}
