package com.r7trztrz.roachopia.core.live;

import com.r7trztrz.roachopia.core.live.auth.LoginListener;

import java.util.concurrent.CompletionStage;

/**
 * User operations above a single transport. Each successful manual change begins a fresh room session.
 *
 * @author Simon Tian
 */
public interface LiveConnectionManager {
    /** Blank input requests the signed-in account's room. Returns only after the first acknowledgement. */
    CompletionStage<LiveConnectionRequest> connect(String input, LiveConnectionRequest.Mode mode,
                                                  LoginListener login, LiveClientListener events);

    /** Stop the room, including pending retries. An authenticated room also ends the login. */
    CompletionStage<Void> disconnect();
}
