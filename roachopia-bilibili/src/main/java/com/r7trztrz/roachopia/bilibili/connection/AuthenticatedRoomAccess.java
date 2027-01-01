package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.auth.room.SessionIdentitySnapshot;
import com.r7trztrz.roachopia.bilibili.http.BilibiliApiException;
import com.r7trztrz.roachopia.bilibili.room.ChannelInfo;
import com.r7trztrz.roachopia.bilibili.room.RoomInfo;

import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;

/**
 * Adapter boundary for one authenticated attempt. Identity checks run on the shared dispatcher.
 *
 * @author Simon Tian
 */
public interface AuthenticatedRoomAccess {
    CompletionStage<SessionIdentitySnapshot> requireIdentity();

    /** Force one shared account check after a negative room acknowledgement. */
    CompletionStage<Void> revalidate();

    /** Recheck the original login and apply local policy before any account-bound request. */
    void authorize(SessionIdentitySnapshot identity, RoomInfo room);

    /** Build the single-use packet on the dispatcher immediately before sending. */
    byte[] joinPacket(ConnectionPlan plan);

    /** Blocking channel discovery on the connection worker after dispatcher authorization. */
    ChannelInfo resolveChannel(SessionIdentitySnapshot identity, RoomInfo room, Supplier<Duration> remaining)
            throws BilibiliApiException, InterruptedException;
}
