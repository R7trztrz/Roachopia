package com.r7trztrz.roachopia.core.entity;

import com.r7trztrz.roachopia.core.roach.Roach;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.tool.ToolId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies canister capacity, ownership of the sealed snapshot and batch pricing.
 *
 * @author Simon Tian
 */
class DustCanisterTest {
    private static List<Corpse> ordinaryLoad(int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> Corpse.from(Roach.entering(i, 0, 0), ToolId.SLIPPER, true, 0))
                .toList();
    }

    private static Corpse valuedCorpse(UUID id, long value) {
        return new Corpse(id, 0, 0, 0, RoachAppearance.DEFAULT, ToolId.INSECTICIDE, false, value, 0);
    }

    @ParameterizedTest
    @CsvSource({"1, 5", "3, 15", "19, 95", "20, 100"})
    void pricesPartialAndFullLoads(int count, long expectedValue) {
        DustCanister canister = DustCanister.eject(12, 30, ordinaryLoad(count));

        assertEquals(count, canister.count());
        assertEquals(expectedValue, canister.totalSaleValue());
    }

    @Test
    void sealsMixedValuesBeforeTheVacuumIsReused() {
        List<Corpse> load = new ArrayList<>(ordinaryLoad(15));
        for (int i = 0; i < 4; i++) {
            load.add(valuedCorpse(UUID.randomUUID(), 20));
        }
        load.add(valuedCorpse(UUID.randomUUID(), 100));
        DustCanister canister = DustCanister.eject(12, 30, load);
        assertEquals(load, canister.contents());

        load.clear();
        assertEquals(20, canister.count());
        assertEquals(20, canister.contents().size());
        assertEquals(255L, canister.totalSaleValue());
        assertThrows(UnsupportedOperationException.class, canister.contents()::clear);
    }

    @Test
    void preservesIdentityAndContentsAcrossMoves() {
        List<Corpse> load = ordinaryLoad(1);
        DustCanister canister = DustCanister.eject(0, 0, load);
        WorldEntity entity = canister;
        UUID id = entity.id();
        assertNotEquals(load.get(0).id(), id);
        assertNotEquals(DustCanister.eject(0, 0, ordinaryLoad(1)).id(), id);

        canister.reposition(-2.5, 123);
        assertEquals(id, entity.id());
        assertEquals(-2.5, entity.x());
        assertEquals(123, entity.y());
        assertEquals(load, canister.contents());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 21})
    void rejectsEmptyAndOversizedLoads(int count) {
        assertThrows(IllegalArgumentException.class, () -> DustCanister.eject(0, 0, ordinaryLoad(count)));
    }

    @Test
    void rejectsDuplicateIdentityEvenIfTheValuesDiffer() {
        UUID id = UUID.randomUUID();
        List<Corpse> load = List.of(valuedCorpse(id, 5), valuedCorpse(id, 10));
        assertThrows(IllegalArgumentException.class, () -> DustCanister.eject(0, 0, load));
    }

    @Test
    void rejectsOverflowInsteadOfWrappingThePrice() {
        List<Corpse> load = List.of(valuedCorpse(UUID.randomUUID(), Long.MAX_VALUE),
                valuedCorpse(UUID.randomUUID(), 1));
        assertThrows(ArithmeticException.class, () -> DustCanister.eject(0, 0, load));
    }

    @Test
    void rejectsMissingIdentityOrContents() {
        assertThrows(NullPointerException.class, () -> new DustCanister(null, 0, 0, ordinaryLoad(1)));
        assertThrows(NullPointerException.class, () -> DustCanister.eject(0, 0, null));
        assertThrows(NullPointerException.class, () -> DustCanister.eject(0, 0, Collections.singletonList(null)));
    }

    @ParameterizedTest
    @CsvSource({"NaN, 0", "0, Infinity", "-Infinity, 0"})
    void invalidMovesLeaveBothCoordinatesUnchanged(double x, double y) {
        DustCanister canister = DustCanister.eject(1, 2, ordinaryLoad(1));
        assertThrows(IllegalArgumentException.class, () -> canister.reposition(x, y));
        assertEquals(1, canister.x());
        assertEquals(2, canister.y());
    }
}
