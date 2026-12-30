package com.r7trztrz.roachopia.bilibili.session;

import com.r7trztrz.roachopia.bilibili.event.BilibiliCommand;
import com.r7trztrz.roachopia.bilibili.protocol.Packet;
import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

/**
 * Session-side events for one connection attempt, delivered on its serial
 * dispatcher. Handlers return promptly and may reject a packet by throwing
 * a LiveConnectionException. Only the handshake handler can confirm a join.
 *
 * @author Simon Tian
 */
public interface PacketListener {
    void onOpen();

    /** Read for each packet, including packets following an acknowledgement in the same message. */
    boolean isJoined();

    void onAuthReply(Packet packet);

    void onHeartbeatReply(Packet packet);

    void onBusinessMessage(BilibiliCommand command);

    void onClosed(int statusCode);

    void onFailure(Reason reason);
}
