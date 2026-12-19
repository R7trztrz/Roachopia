package com.r7trztrz.roachopia.core.behavior;

/**
 * Contact with the mouse at the latest sample. Only the first sample of
 * each encounter may trigger a reaction, even if the cursor stays close.
 *
 * @author Simon Tian
 */
public enum MouseProximity {
    OUTSIDE, ENTERED, NEAR
}
