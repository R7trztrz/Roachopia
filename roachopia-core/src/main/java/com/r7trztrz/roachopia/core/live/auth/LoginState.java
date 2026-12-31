package com.r7trztrz.roachopia.core.live.auth;

/**
 * Authentication is independent of transport connectivity and broadcast status.
 *
 * @author Simon Tian
 */
public enum LoginState {
    LOGGED_OUT,
    GENERATING_QR,
    WAITING_FOR_SCAN,
    WAITING_FOR_CONFIRMATION,
    VERIFYING,
    LOGGED_IN,
    QR_EXPIRED,
    SESSION_EXPIRED,
    FAILED
}
