package com.r7trztrz.roachopia.core.roach;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies entity identity, shared defaults and construction invariants without JavaFX.
 *
 * @author Simon Tian
 */
class RoachTest {
    @Test
    void ordinaryRoachesHaveUniqueIdentitiesAndSharedDefaults() {
        Roach first = Roach.entering(-32, 20.5, 0);
        Roach second = Roach.entering(40, -32, 90);

        assertNotEquals(first.id(), second.id());
        assertEquals(RoachState.ENTERING, first.state());
        assertEquals(-32, first.x());
        assertEquals(20.5, first.y());
        assertEquals(-32, second.y());
        assertSame(RoachAttributes.DEFAULT, first.attributes());
        assertSame(first.attributes(), second.attributes());
        assertSame(RoachAppearance.DEFAULT, first.appearance());
        assertSame(first.appearance(), second.appearance());
        assertEquals(new RoachAttributes(80, 200, 360, 1), first.attributes());
        String common = "roachopia:common";
        assertEquals(new RoachAppearance(common, common, common, common), first.appearance());
    }

    @Test
    void customAppearanceAndMovementAreIndependent() {
        UUID id = UUID.randomUUID();
        String common = "roachopia:common";
        var redWings = new RoachAppearance(common, common, "roachopia:red-wings", common);
        var fast = new RoachAttributes(120, 350, 360, 1);
        var red = new Roach(id, RoachAttributes.DEFAULT, redWings, 1, 2, 0, RoachState.IDLE);
        var speedy = new Roach(UUID.randomUUID(), fast, RoachAppearance.DEFAULT, 1, 2, 0, RoachState.WALKING);

        assertEquals(id, red.id());
        assertEquals(RoachState.IDLE, red.state());
        assertEquals("roachopia:red-wings", red.appearance().wingsId());
        assertSame(RoachAttributes.DEFAULT, red.attributes());
        assertSame(RoachAppearance.DEFAULT, speedy.appearance());
        assertEquals(350, speedy.attributes().runSpeed());
        assertEquals(RoachState.WALKING, speedy.state());
    }

    @ParameterizedTest
    @CsvSource({"0,0", "360,0", "-720,0", "-45,315", "765.25,45.25", "-0.25,359.75"})
    void normalizesHeadings(double input, double expected) {
        assertEquals(expected, Roach.entering(0, 0, input).heading());
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY})
    void rejectsNonFinitePose(double value) {
        assertThrows(IllegalArgumentException.class, () -> Roach.entering(value, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> Roach.entering(0, value, 0));
        assertThrows(IllegalArgumentException.class, () -> Roach.entering(0, 0, value));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -1, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY})
    void rejectsInvalidCapabilities(double value) {
        assertThrows(IllegalArgumentException.class, () -> new RoachAttributes(value, 200, 360, 1));
        assertThrows(IllegalArgumentException.class, () -> new RoachAttributes(80, value, 360, 1));
        assertThrows(IllegalArgumentException.class, () -> new RoachAttributes(80, 200, value, 1));
        assertThrows(IllegalArgumentException.class, () -> new RoachAttributes(80, 200, 360, value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "common", ":common", "roachopia:", "roachopia:../wings"})
    void rejectsInvalidPackIds(String value) {
        String common = "roachopia:common";
        assertThrows(IllegalArgumentException.class, () -> new RoachAppearance(common, common, value, common));
    }

    @Test
    void requiresIdentityTraitsAndState() {
        var attributes = RoachAttributes.DEFAULT;
        var appearance = RoachAppearance.DEFAULT;
        var id = UUID.randomUUID();
        var idle = RoachState.IDLE;
        assertThrows(NullPointerException.class, () -> new Roach(null, attributes, appearance, 0, 0, 0, idle));
        assertThrows(NullPointerException.class, () -> new Roach(id, null, appearance, 0, 0, 0, idle));
        assertThrows(NullPointerException.class, () -> new Roach(id, attributes, null, 0, 0, 0, idle));
        assertThrows(NullPointerException.class, () -> new Roach(id, attributes, appearance, 0, 0, 0, null));
    }
}
