package com.r7trztrz.roachopia.desktop.shop;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.economy.PurchaseService;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.tool.ToolSpec;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static com.r7trztrz.roachopia.desktop.shop.ShopCatalog.Status.*;
import static com.r7trztrz.roachopia.desktop.shop.ToolComparison.Attribute.*;
import static com.r7trztrz.roachopia.desktop.shop.ToolComparison.Change.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises live shop queries with the shipped catalog and isolated player state.
 *
 * @author Simon Tian
 */
class ShopCatalogTest {
    private ToolCatalog tools;
    private DeveloperProgress dev;
    private ShopCatalog shop;

    @BeforeEach
    void setup() throws IOException {
        tools = ToolCatalogLoader.load();
        dev = new DeveloperProgress(tools);
        shop = new ShopCatalog(tools, dev.player());
    }

    @Test
    void obsoleteCheckoutRequestsCannotChangeIntentOrChargeTwice() {
        var equipped = new java.util.ArrayList<ToolId>();
        var checkout = new ShopCheckout(dev.player(), tool -> equipped.add(tool.id()));
        var staleEquip = shop.details(SPONGE).selected();
        dev.reset();
        dev.addCoins(1000);
        checkout.submit(staleEquip);
        assertFalse(dev.player().equipment().owns(SPONGE));
        assertEquals(1000, shop.balance());
        var purchase = shop.details(SPONGE).selected();
        checkout.submit(purchase);
        checkout.submit(purchase);
        assertEquals(List.of(SPONGE), equipped);
        assertEquals(600, shop.balance());
        checkout.submit(shop.details(TISSUE).selected());
        checkout.submit(purchase);
        assertEquals(List.of(SPONGE, TISSUE), equipped);
        assertEquals(TISSUE, shop.defaultSelection(ShopCategory.CLEANING).orElseThrow());
        dev.reset();
        checkout.submit(purchase);
        assertEquals(0, shop.balance());
        assertFalse(dev.player().equipment().owns(SPONGE));
        assertEquals(2, equipped.size());
    }

    @Test
    void sixTabsExposeOnlyThreePlayableUpgradePaths() {
        assertEquals(List.of("击杀工具", "清洁工具", "拾取工具", "捕捉工具", "养殖设施", "特殊工具"),
                Arrays.stream(ShopCategory.values()).map(ShopCategory::title).toList());
        int count = 0;
        for (var tab : ShopCategory.values()) {
            var cards = shop.products(tab);
            count += cards.size();
            if (tab.slot().isEmpty()) {
                assertTrue(cards.isEmpty());
                assertTrue(shop.defaultSelection(tab).isEmpty());
            } else {
                assertEquals(IntStream.rangeClosed(1, 5).boxed().toList(),
                        cards.stream().map(ShopCatalog.Product::level).toList());
                assertEquals(cards.get(0).id(), shop.defaultSelection(tab).orElseThrow());
                assertThrows(UnsupportedOperationException.class, cards::clear);
            }
        }
        assertEquals(15, count);
    }

    @Test
    void prerequisitesBeforeBalanceAndEquippedBeforeOwned() {
        dev.reset();
        assertEquals(EQUIPPED, shop.details(TISSUE).selected().status());
        var sponge = shop.details(SPONGE).selected();
        assertEquals(INSUFFICIENT_FUNDS, sponge.status());
        assertEquals(400, sponge.shortfall());
        var locked = shop.details(BRUSH).selected();
        assertEquals(LOCKED, locked.status());
        assertEquals(SPONGE, locked.requiredTool().orElseThrow());
        dev.addCoins(400);
        assertEquals(AVAILABLE, shop.details(SPONGE).selected().status());
        assertEquals(INSUFFICIENT_FUNDS, sponge.status());
        assertTrue(new PurchaseService(dev.player()).purchase(SPONGE).successful());
        assertEquals(EQUIPPED, shop.details(SPONGE).selected().status());
        assertEquals(OWNED, shop.details(TISSUE).selected().status());
        assertEquals(SPONGE, shop.defaultSelection(ShopCategory.CLEANING).orElseThrow());
        dev.player().equipment().equip(TISSUE);
        assertEquals(TISSUE, shop.details(BRUSH).equipped().id());
        assertEquals(3500, shop.details(BRUSH).selected().shortfall());
        dev.addCoins(3500);
        assertEquals(AVAILABLE, shop.details(BRUSH).selected().status());
        assertEquals(LOCKED, shop.details(ELECTRIC_SWATTER).selected().status());
    }

    @Test
    void allSameSlotPairsAreLocalizedReadOnlyAndReversible() {
        for (var status : ShopCatalog.Status.values()) {
            assertFalse(status.label().isBlank());
        }
        for (var id : ToolId.values()) {
            for (var item : tools.toolsIn(id.category())) {
                dev.player().equipment().equip(item.id());
                var details = shop.details(id);
                assertEquals(item.id(), details.equipped().id());
                assertEquals(tools.get(id).price(), details.selected().price());
                assertFalse(details.selected().name().isBlank());
                assertFalse(details.description().isBlank());
                assertFalse(details.usage().isBlank());
                assertFalse(details.rows().isEmpty());
                var reverse = ToolComparison.compare(tools.get(id).spec(), item.spec());
                for (var row : details.rows()) {
                    assertFalse(row.attribute().label().isBlank());
                    var inverse = reverse.stream().filter(r -> r.attribute() == row.attribute()).findFirst().orElseThrow();
                    assertEquals(row.currentMeter(), inverse.selectedMeter());
                    assertEquals(row.selectedMeter(), inverse.currentMeter());
                    assertEquals(row.current(), inverse.selected());
                    assertEquals(row.selected(), inverse.current());
                    assertEquals(switch (row.change()) {
                        case BETTER -> WORSE;
                        case WORSE -> BETTER;
                        default -> row.change();
                    }, inverse.change());
                    if (id == item.id()) {
                        assertEquals(SAME, row.change());
                    }
                    if (row.attribute() != CAPACITY && row.attribute() != BOUNCES) {
                        assertFalse(row.selected().matches(".*[0-9].*"));
                    }
                }
                assertEquals(item.id(), dev.player().equipment().equipped(id.category()).id());
            }
        }
        assertEquals(0, dev.player().wallet().balance());
    }

    @Test
    void metersReflectActualBandsOnlyForGradedAttributes() {
        dev.player().equipment().equip(CLEANING_SPRAY);
        var range = row(ELECTRIC_SCRUBBER, RANGE);
        assertEquals(new ToolComparison.Meter(6, 6), range.currentMeter());
        assertEquals(range.currentMeter(), range.selectedMeter());
        var power = row(ELECTRIC_SCRUBBER, POWER);
        assertEquals(new ToolComparison.Meter(4, 5), power.currentMeter());
        assertEquals(new ToolComparison.Meter(5, 5), power.selectedMeter());
        assertEquals(0, row(ELECTRIC_SCRUBBER, CONTACT).currentMeter().total());
        assertEquals(0, row(POWER_VACUUM, CAPACITY).selectedMeter().total());
        assertEquals(0, row(CHAIN_STUN_GUN, BOUNCES).selectedMeter().total());
        assertEquals(1, row(CHAIN_STUN_GUN, RECHARGE).selectedMeter().filled());
        assertEquals(5, row(ELECTRIC_SWATTER, RECHARGE).selectedMeter().filled());
    }

    @Test
    void equalCleaningRadiiDoNotImplyEqualPowerOrOperation() {
        dev.player().equipment().equip(CLEANING_SPRAY);
        assertEquals(SAME, row(ELECTRIC_SCRUBBER, RANGE).change());
        assertEquals(BETTER, row(ELECTRIC_SCRUBBER, POWER).change());
        assertEquals(DIFFERENT, row(ELECTRIC_SCRUBBER, METHOD).change());
        assertEquals(DIFFERENT, row(ELECTRIC_SCRUBBER, CONTACT).change());
    }

    @Test
    void chainRangeIsDistinctFromAreaAndShorterRechargeIsBetter() {
        assertEquals(BETTER, row(ELECTRIC_SWATTER, RECHARGE).change());
        assertEquals(BETTER, row(ELECTRIC_SWATTER, SPLATTER).change());
        assertEquals(WORSE, row(CHAIN_STUN_GUN, RECHARGE).change());
        assertEquals(DIFFERENT, row(CHAIN_STUN_GUN, CHAIN_RANGE).change());
        assertEquals(DIFFERENT, row(CHAIN_STUN_GUN, RANGE).change());
        assertEquals("25", row(CHAIN_STUN_GUN, BOUNCES).selected());
    }

    @Test
    void vacuumCapacityAndIntakeFollowConfiguredValues() {
        dev.player().equipment().equip(HAND_VACUUM);
        assertEquals("10", row(POWER_VACUUM, CAPACITY).current());
        assertEquals("20", row(POWER_VACUUM, CAPACITY).selected());
        assertEquals(BETTER, row(POWER_VACUUM, INTAKE).change());
        assertEquals(DIFFERENT, row(POWER_VACUUM, EJECTION).change());
        var changed = ToolComparison.compare(tools.get(HAND_VACUUM).spec(),
                new ToolSpec.VacuumSpec(64, 7, .2, true));
        assertTrue(changed.stream().anyMatch(r -> r.attribute() == CAPACITY && r.selected().equals("7")));
        assertTrue(changed.stream().anyMatch(r -> r.attribute() == INTAKE && r.change() == WORSE));
    }

    private ToolComparison.Row row(ToolId selected, ToolComparison.Attribute key) {
        return shop.details(selected).rows().stream().filter(r -> r.attribute() == key).findFirst().orElseThrow();
    }
}
