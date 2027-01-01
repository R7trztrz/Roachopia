package com.r7trztrz.roachopia.core.live.auth;

import java.util.UUID;

/**
 * Ordered callbacks on the serial dispatcher. Return promptly and keep the login ID
 * when posting UI work so a delayed update cannot replace a newer challenge.
 *
 * @author Simon Tian
 */
public interface LoginListener {
    /** The first notification for each attempt is GENERATING_QR with a fresh ID. */
    void onStateChanged(UUID loginId, LoginSnapshot snapshot);

    /** Session checks do not repeat the login success callback. */
    default void onSessionHealthChanged(UUID loginId, SessionHealth health) {}

    /** Optional enrichment never repeats the successful login transition. */
    default void onIdentityUpdated(UUID loginId, LoginIdentity identity) {}

    /** First display or return from phone confirmation. Never log or persist the matrix. */
    void onQrCode(UUID loginId, LoginQrCode code);
}
