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
