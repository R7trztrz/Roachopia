package com.r7trztrz.roachopia.core.entity;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.roach.RoachAttributes;
import com.r7trztrz.roachopia.core.roach.RoachState;
import com.r7trztrz.roachopia.core.tool.ToolId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies identity continuity, kill outcomes and the pickup boundary in game time.
 *
 * @author Simon Tian
 */
class CorpseTest {
    @Test
    void capturesTheOriginalIdentityPartsAndPose() {
        String common = "roachopia:common";
        RoachAppearance parts = new RoachAppearance(common, common, "roachopia:red", common);
        Roach roach = new Roach(UUID.randomUUID(), RoachAttributes.DEFAULT, parts,
                -12.5, 36, -90, RoachState.ENTERING);
        WorldEntity living = roach;
        Corpse corpse = Corpse.from(roach, ToolId.SLIPPER, true, 3);
        WorldEntity remains = corpse;
        roach.reposition(80, 90, 45);

        assertEquals(living.id(), remains.id());
        assertEquals(-12.5, remains.x());
        assertEquals(36, remains.y());
        assertEquals(270, corpse.heading());
        assertEquals(parts, corpse.appearance());
        assertEquals(5L, corpse.saleValue());
    }

    @ParameterizedTest
    @CsvSource({
            "SLIPPER, true, PHYSICAL, FLATTENED",
            "SWATTER, true, PHYSICAL, FLATTENED",
            "ELECTRIC_SWATTER, true, ELECTRIC, FLATTENED",
            "ELECTRIC_SWATTER, false, ELECTRIC, CHARRED",
            "INSECTICIDE, false, POISON, NORMAL",
            "CHAIN_STUN_GUN, false, ELECTRIC, CHARRED"
    })
    void recordsTheResolvedOutcome(ToolId tool, boolean splattered, DeathCause cause, CorpseAppearance pose) {
        Corpse corpse = Corpse.from(Roach.entering(1, 2, 3), tool, splattered, 0);

        assertEquals(tool, corpse.killingTool());
        assertEquals(splattered, corpse.splattered());
        assertEquals(cause, corpse.deathCause());
        assertEquals(pose, corpse.corpseAppearance());
    }

    @ParameterizedTest
    @CsvSource({"SLIPPER, false", "SWATTER, false", "INSECTICIDE, true", "CHAIN_STUN_GUN, true"})
    void rejectsContradictoryOutcomes(ToolId tool, boolean splattered) {
        assertThrows(IllegalArgumentException.class,
                () -> Corpse.from(Roach.entering(0, 0, 0), tool, splattered, 0));
    }

    @Test
    void becomesCollectibleExactlyWhenTheDeathAnimationEnds() {
        Corpse corpse = Corpse.from(Roach.entering(0, 0, 0), ToolId.SWATTER, true, 8);
        assertFalse(corpse.isCollectible(8));
        assertFalse(corpse.isCollectible(Math.nextDown(8.25)));
        assertTrue(corpse.isCollectible(8.25));
        assertTrue(corpse.isCollectible(100));
    }

    @ParameterizedTest
    @ValueSource(doubles = {-1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void rejectsInvalidGameTimes(double time) {
        Roach roach = Roach.entering(0, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> Corpse.from(roach, ToolId.SLIPPER, true, time));
        Corpse corpse = Corpse.from(roach, ToolId.SLIPPER, true, 0);
        assertThrows(IllegalArgumentException.class, () -> corpse.isCollectible(time));
    }
}
