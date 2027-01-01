package com.r7trztrz.roachopia.core.live.auth;

/**
 * Independent of login, room connectivity and broadcast state.
 *
 * @author Simon Tian
 */
public enum SessionHealth {
    HEALTHY, CHECKING, DEGRADED, EXPIRED
}
