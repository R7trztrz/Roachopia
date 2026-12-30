package com.r7trztrz.roachopia.core.live;

import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;

import java.util.concurrent.CompletionStage;

/**
 * One platform client with at most one active room. Implementations serialize
 * commands and transport callbacks without blocking the caller or requiring JavaFX.
 *
 * @author Simon Tian
 */
public interface LiveClient extends AutoCloseable {
    LivePlatform platform();

    /** Initially DISCONNECTED. Safe to read from other threads. */
    ConnectionState state();

    /** Collect a consistent snapshot asynchronously, including after disconnect. */
    CompletionStage<LiveDiagnostics> diagnostics();

    /**
     * Start a fresh session with a listener scoped to this call. Complete only
     * after the first successful room acknowledgement, including after retries.
     * Reject overlapping calls and calls after close with a failed stage.
     * A terminal failure or cancellation before joining completes exceptionally.
     */
    CompletionStage<Void> connect(LiveConnectionRequest request, LiveClientListener listener);

    /**
     * Cancel pending retries and release the transport. Repeated calls are safe.
     * The client can connect again once this stage completes.
     */
    CompletionStage<Void> disconnect();

    /** Skip only the current backoff. False means there was no pending retry to claim. */
    CompletionStage<Boolean> retryNow();

    /** Permanently stop this client. Repeated calls are safe. */
    @Override
    void close();
}
