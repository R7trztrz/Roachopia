package com.r7trztrz.roachopia.desktop.config;

import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.economy.PurchaseService;
import com.r7trztrz.roachopia.core.economy.PurchaseStatus;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies all upgrade paths with packaged data and a fresh sandbox balance.
 *
 * @author Simon Tian
 */
class PurchaseIntegrationTest {
    @Test
    void sandboxFundsOnlyMissingProductsAndNeverReducesAnExistingBudget() throws IOException {
        var sandbox = new DeveloperProgress(ToolCatalogLoader.load());
        assertEquals(0, sandbox.remainingCost());
        sandbox.reset();
        sandbox.setBalance(500);
        var player = sandbox.player();
        var gear = player.equipment();
        var starter = gear.equipped(ToolCategory.COMBAT).id();
        var next = gear.nextUnlock(ToolCategory.COMBAT).orElseThrow();
        assertTrue(new PurchaseService(player).purchase(next.id()).successful());
        gear.equip(starter);
        assertEquals(329_500, sandbox.remainingCost());
        sandbox.fundRemaining();
        assertEquals(329_500, player.wallet().balance());
        sandbox.addCoins(1);
        sandbox.fundRemaining();
        assertEquals(329_501, player.wallet().balance());
        assertThrows(IllegalArgumentException.class, () -> sandbox.setBalance(-1));
        assertEquals(329_501, player.wallet().balance());
        sandbox.setBalance(0);
        assertEquals(0, player.wallet().balance());
        assertTrue(gear.owns(next.id()));
    }

    @Test
    void completeCatalogCostsExactlyTheBudgetAndNeverChargesTwice() throws IOException {
        var catalog = ToolCatalogLoader.load();
        var sandbox = new DeveloperProgress(catalog);
        sandbox.reset();
        sandbox.addCoins(330_000);
        var player = sandbox.player();
        var service = new PurchaseService(player);
        int bought = 0;
        for (var category : ToolCategory.values()) {
            for (var tool : catalog.toolsIn(category)) {
                if (tool.level() > 1) {
                    var receipt = service.purchase(tool.id());
                    assertTrue(receipt.successful());
                    assertEquals(tool.price(), receipt.charged());
                    assertEquals(tool, player.equipment().equipped(category));
                    bought++;
                }
                assertEquals(PurchaseStatus.ALREADY_OWNED, service.purchase(tool.id()).status());
            }
            assertTrue(player.equipment().nextUnlock(category).isEmpty());
        }
        assertEquals(12, bought);
        assertEquals(15, player.equipment().ownedTools().size());
        assertEquals(0, player.wallet().balance());
    }
}
