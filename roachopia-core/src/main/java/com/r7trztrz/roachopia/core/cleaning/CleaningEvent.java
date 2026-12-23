package com.r7trztrz.roachopia.core.cleaning;

/**
 * A visual cue at a spray target or a stain center, independent of the current pointer.
 *
 * @author Simon Tian
 */
public record CleaningEvent(Kind kind, double x, double y, double timeSeconds) {
    /**
     * Spray, partial cleaning and completed cleaning respectively.
     *
     * @author Simon Tian
     */
    public enum Kind {
        MIST, FOAM, SHINE
    }
}
