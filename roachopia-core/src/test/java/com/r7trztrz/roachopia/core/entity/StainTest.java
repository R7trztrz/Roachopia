package com.r7trztrz.roachopia.core.entity;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.tool.ToolId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.SplittableRandom;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies stain creation, independent durability and visual feedback without JavaFX.
 *
 * @author Simon Tian
 */
class StainTest {
    private static Corpse splatteredCorpse() {
        return Corpse.from(Roach.entering(-12.5, 80, 45), ToolId.ELECTRIC_SWATTER, true, 2);
    }

    @Test
    void usesDeathPositionAndIndependentIdentity() {
        Corpse corpse = splatteredCorpse();
        Stain stain = Stain.from(corpse, new SplittableRandom(1));

        assertEquals(corpse.deathTimeSeconds(), stain.createdAtSeconds());
        assertNotEquals(corpse.id(), stain.id());
        assertEquals(corpse.x(), stain.x());
        assertEquals(corpse.y(), stain.y());
    }

    @Test
    void overlappingStainsKeepSeparateProgressAndStableSeededArtwork() {
        Stain a = Stain.from(splatteredCorpse(), new SplittableRandom(42));
        Stain b = Stain.from(splatteredCorpse(), new SplittableRandom(42));
        a.clean(2);

        assertNotEquals(a.id(), b.id());
        assertEquals(3, a.durability());
        assertEquals(5, b.durability());
        assertEquals(a.shape(), b.shape());
        assertEquals(a.rotation(), b.rotation());
        assertTrue(a.rotation() >= 0 && a.rotation() < 360);
        assertEquals(128.0, a.size());
    }

    @Test
    void rejectsAnElectricSwatterKillWithoutSplatter() {
        Corpse corpse = Corpse.from(Roach.entering(10, 10, 0), ToolId.ELECTRIC_SWATTER, false, 0);
        assertThrows(IllegalArgumentException.class, () -> Stain.from(corpse, new SplittableRandom(3)));
    }

    @Test
    void fadesByFifteenPercentagePointsUntilTheLastWipe() {
        Stain stain = Stain.from(splatteredCorpse(), new SplittableRandom(5));
        assertEquals(5, stain.maxDurability());
        for (double opacity : new double[]{1, .85, .70, .55, .40}) {
            assertEquals(opacity, stain.opacity(), 1e-12);
            stain.clean(1);
        }
        assertEquals(0.0, stain.opacity());
    }

    @ParameterizedTest
    @CsvSource({"1,5", "2,3", "3,2", "4,2", "5,1", "2147483647,1"})
    void reportsCompletionOnlyOnce(int power, int applications) {
        Stain stain = Stain.from(splatteredCorpse(), new SplittableRandom(7));
        for (int i = 1; i < applications; i++) {
            assertFalse(stain.clean(power));
            assertFalse(stain.isClean());
        }
        assertTrue(stain.clean(power));
        assertTrue(stain.isClean());
        assertFalse(stain.clean(power));
        assertEquals(0, stain.durability());
    }

    @Test
    void strongerStainsFadeRelativeToTheirOwnDurability() {
        Stain stain = new Stain(UUID.randomUUID(), 10, 20, Stain.Shape.OVAL, 90, 160, 10);
        stain.clean(5);
        assertEquals(5, stain.durability());
        assertEquals(.625, stain.opacity());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void rejectsInvalidPowerWithoutChangingProgress(int power) {
        Stain stain = Stain.from(splatteredCorpse(), new SplittableRandom(8));
        assertThrows(IllegalArgumentException.class, () -> stain.clean(power));
        assertEquals(5, stain.durability());
    }

    @ParameterizedTest
    @CsvSource({"NaN,0,128,5", "0,-1,128,5", "0,360,128,5", "0,NaN,128,5",
            "0,0,Infinity,5", "0,0,0,5", "0,0,128,0"})
    void rejectsInvalidGeometryOrDurability(double x, double rotation, double size, int durability) {
        assertThrows(IllegalArgumentException.class,
                () -> new Stain(UUID.randomUUID(), x, 0, Stain.Shape.ROUND, rotation, size, durability));
    }
}
