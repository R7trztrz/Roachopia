package com.r7trztrz.roachopia.bilibili.transport;

import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.util.concurrent.CompletionStage;

/**
 * Notifications for one transport on its owner's serial dispatcher. Callbacks
 * must return promptly. Socket readiness does not acknowledge room membership.
 *
 * @author Simon Tian
 */
public interface TransportListener {
    void onOpen();

    /** Complete after consumption to allow the next receive callback. */
    CompletionStage<Void> onMessage(byte[] message);

    /** Invalidate pending consumption on an owner's close without reporting a peer failure. */
    default void onLocalClose() {}

    /** Only remote closure is reported. Never propagate the peer's free-form text. */
    void onClosed(int statusCode);

    void onFailure(Reason reason);
}
