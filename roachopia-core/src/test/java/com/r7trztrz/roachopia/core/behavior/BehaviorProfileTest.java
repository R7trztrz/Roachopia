package com.r7trztrz.roachopia.core.behavior;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks behavior invariants independently of the desktop resource format.
 *
 * @author Simon Tian
 */
class BehaviorProfileTest {
    private final DurationRange duration = new DurationRange(1, 1);
    private final Decisions weights = new Decisions(1, 0, 0, 0, 2);

    @Test
    void rejectsInvalidDurationsAndFlightParameters() {
        assertThrows(IllegalArgumentException.class, () -> new DurationRange(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new DurationRange(2, 1));
        assertThrows(IllegalArgumentException.class, () -> new DurationRange(1, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new Flight(true, 0, duration, 1));
        assertThrows(IllegalArgumentException.class, () -> new Flight(false, 260, duration, -1));
    }

    @Test
    void validatesPerceptionAndAllowsProbabilityEndpoints() {
        var perception = new Perception(120, 150, 1, 0.25, 0, duration, 0, 0);
        assertEquals(1, perception.startleProbability());
        assertThrows(IllegalArgumentException.class,
                () -> new Perception(120, 120, 1, 0.25, 3, duration, 30, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new Perception(120, 150, Double.NaN, 0.25, 3, duration, 30, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new Perception(120, 150, 1, 0.25, 3, duration, 30, 1.1));
        assertThrows(IllegalArgumentException.class,
                () -> new Perception(120, 150, 1, 0.25, 3, duration, 95, 0));
    }

    @Test
    void requiresUsableGroundDecisionsAndTurnBands() {
        assertThrows(IllegalArgumentException.class, () -> new Decisions(0, 0, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new Decisions(1, -1, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new TurnBand(30, 20, 5));
        assertThrows(IllegalArgumentException.class, () -> new TurnBand(1, 181, 1));
        assertThrows(IllegalArgumentException.class, () -> profile(List.of()));
        assertThrows(IllegalArgumentException.class, () -> profile(List.of(new TurnBand(1, 180, 0))));
    }

    @Test
    void sharedDefaultsCannotBeMutatedThroughCallerOwnedLists() {
        var bands = new ArrayList<>(List.of(new TurnBand(15, 45, 1)));
        var profile = profile(bands);
        bands.clear();
        assertEquals(1, profile.turns().size());
        assertThrows(UnsupportedOperationException.class, () -> profile.turns().clear());
        assertFalse(profile.flight().enabled());
    }

    private BehaviorProfile profile(List<TurnBand> bands) {
        return new BehaviorProfile(1, duration, duration, duration, 0.15,
                new Flight(false, 260, duration, 30),
                new Perception(120, 150, 0.65, 0.25, 3, duration, 30, 0.05), bands, weights, weights);
    }
}
