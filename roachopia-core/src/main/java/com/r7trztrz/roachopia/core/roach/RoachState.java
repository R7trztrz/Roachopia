package com.r7trztrz.roachopia.core.roach;

/**
 * Describes the current movement phase of a roach.
 *
 * @author Simon Tian
 */
public enum RoachState {
    /** Crossing a screen edge before normal boundary handling begins. */
    ENTERING,
    IDLE,
    WALKING,
    RUNNING,
    STARTLED,
    ESCAPING,
    FLYING,
    BRAKING,
    TURNING
}
