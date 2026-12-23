package com.r7trztrz.roachopia.core.tool;

import com.r7trztrz.roachopia.core.entity.DustCanister;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the prototype's tool combinations and rejects invalid gameplay data before use.
 *
 * @author Simon Tian
 */
class ToolDefinitionTest {
    @ParameterizedTest
    @CsvSource({
            "SLIPPER,1,0", "SWATTER,2,500", "ELECTRIC_SWATTER,3,4500",
            "INSECTICIDE,4,25000", "CHAIN_STUN_GUN,5,80000",
            "TISSUE,1,0", "SPONGE,2,400", "BRUSH,3,3500",
            "CLEANING_SPRAY,4,20000", "ELECTRIC_SCRUBBER,5,60000",
            "TWEEZERS,1,0", "TONGS,2,600", "SCOOP,3,5500",
            "HAND_VACUUM,4,30000", "POWER_VACUUM,5,100000"
    })
    void acceptsTheIntendedActionForEveryTool(ToolId id, int level, long price) {
        ToolSpec spec = ToolFixtures.specFor(id);
        ToolDefinition definition = new ToolDefinition(id, level, price, spec);
        assertSame(spec, definition.spec());
        assertEquals(id.category(), definition.category());
    }

    @Test
    void rejectsMissingValuesAndInvalidPurchaseData() {
        var spec = new ToolSpec.WipeSpec(24, 1, 24);
        assertThrows(NullPointerException.class, () -> new ToolDefinition(null, 1, 0, spec));
        assertThrows(NullPointerException.class, () -> new ToolDefinition(ToolId.TISSUE, 1, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new ToolDefinition(ToolId.TISSUE, 0, 0, spec));
        assertThrows(IllegalArgumentException.class, () -> new ToolDefinition(ToolId.TISSUE, 1, 1, spec));
        assertThrows(IllegalArgumentException.class, () -> new ToolDefinition(ToolId.SPONGE, 2, -1, spec));
    }

    @Test
    void rejectsWrongActionsEvenWithinTheSameSlot() {
        var spray = new ToolSpec.SprayCleanSpec(64, 4);
        assertThrows(IllegalArgumentException.class, () -> new ToolDefinition(ToolId.INSECTICIDE, 4, 25000, spray));
        assertThrows(IllegalArgumentException.class, () -> new ToolDefinition(ToolId.BRUSH, 3, 3500, spray));
        assertThrows(IllegalArgumentException.class,
                () -> new ToolDefinition(ToolId.SCOOP, 3, 5500, new ToolSpec.GrabSpec(40, 5)));
    }

    @Test
    void physicalStrikesCannotProduceInvalidCorpseOutcomes() {
        var strike = new ToolSpec.StrikeSpec(32, .35, .08, .5, 96);
        assertThrows(IllegalArgumentException.class, () -> new ToolDefinition(ToolId.SLIPPER, 1, 0, strike));
        assertThrows(IllegalArgumentException.class, () -> new ToolDefinition(ToolId.SWATTER, 2, 500, strike));
    }

    @Test
    void distinguishesFullVacuumBehaviorAndChecksCanisterCapacity() {
        var manual = new ToolSpec.VacuumSpec(64, 10, .125, false);
        var automatic = new ToolSpec.VacuumSpec(96, DustCanister.CAPACITY, .07, true);
        assertThrows(IllegalArgumentException.class, () -> new ToolDefinition(ToolId.HAND_VACUUM, 4, 30000, automatic));
        assertThrows(IllegalArgumentException.class, () -> new ToolDefinition(ToolId.POWER_VACUUM, 5, 100000, manual));
        assertThrows(IllegalArgumentException.class,
                () -> new ToolSpec.VacuumSpec(96, DustCanister.CAPACITY + 1, .07, true));
    }

    @Test
    void validatesStartleAndExposureParameters() {
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.StrikeSpec(32, .35, .08, 1, 31));
        assertDoesNotThrow(() -> new ToolSpec.SprayAttackSpec(80, .25, 0, .5));
        for (double invalid : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new ToolSpec.StrikeSpec(32, .35, .08, 1, invalid));
            assertThrows(IllegalArgumentException.class, () -> new ToolSpec.SprayAttackSpec(80, .25, invalid, .5));
        }
    }

    @Test
    void validatesStrikeDelayAndProbabilityAtTheirBoundaries() {
        assertDoesNotThrow(() -> new ToolSpec.StrikeSpec(32, .35, 0, 0, 96));
        assertDoesNotThrow(() -> new ToolSpec.StrikeSpec(32, .35, .35, 1, 96));
        for (double invalid : new double[]{-.01, 1.01, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new ToolSpec.StrikeSpec(32, .35, invalid, 1, 96));
            assertThrows(IllegalArgumentException.class, () -> new ToolSpec.StrikeSpec(32, .35, 0, invalid, 96));
        }
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.StrikeSpec(32, .35, .36, 1, 96));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void requiresFinitePositiveDistancesAndIntervals(double invalid) {
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.StrikeSpec(32, invalid, 0, 1, 96));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.SprayAttackSpec(invalid, .25, .15, .5));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.SprayAttackSpec(80, invalid, .15, .5));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.SprayAttackSpec(80, .25, .15, invalid));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.ChainLightningSpec(.8, invalid, 25, .025));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.ChainLightningSpec(.8, 180, 25, invalid));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.WipeSpec(24, 1, invalid));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.SprayCleanSpec(invalid, 4));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.ScrubSpec(96, 5, invalid));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.GrabSpec(invalid, 1));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.ScoopSpec(invalid, 5));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.VacuumSpec(96, 20, invalid, true));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void requiresPositivePowerCapacityAndBounceCount(int invalid) {
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.ChainLightningSpec(.8, 180, invalid, .025));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.WipeSpec(24, invalid, 24));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.SprayCleanSpec(64, invalid));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.ScrubSpec(96, invalid, .32));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.GrabSpec(16, invalid));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.ScoopSpec(40, invalid));
        assertThrows(IllegalArgumentException.class, () -> new ToolSpec.VacuumSpec(64, invalid, .125, false));
    }
}
