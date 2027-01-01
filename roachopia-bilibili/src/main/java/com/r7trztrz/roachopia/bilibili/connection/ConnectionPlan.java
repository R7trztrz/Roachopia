package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.room.ChannelEndpoint;
import com.r7trztrz.roachopia.bilibili.room.ChannelInfo;
import com.r7trztrz.roachopia.bilibili.room.RoomInfo;

import java.util.Objects;

/**
 * Single-use input to the transport. Keep this credential-bearing snapshot
 * inside the adapter, separate from public connection notifications.
 *
 * @author Simon Tian
 */
public record ConnectionPlan(RoomInfo room, ChannelInfo channel, ChannelEndpoint endpoint,
                             JoinIdentity identity) {
    public ConnectionPlan(RoomInfo room, ChannelInfo channel, ChannelEndpoint endpoint) {
        this(room, channel, endpoint, new JoinIdentity.Anonymous());
    }

    public ConnectionPlan {
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(room, "room");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(endpoint, "endpoint");
        if (room.roomId() != channel.roomId() || !channel.endpoints().contains(endpoint)) {
            throw new IllegalArgumentException("Inconsistent connection plan");
        }
    }

    @Override
    public String toString() {
        return "ConnectionPlan[" + identity + "]";
    }
}
