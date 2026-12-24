package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.collection.CollectionSystem;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks pricing snapshots and single settlement of the current cargo.
 *
 * @author Simon Tian
 */
class SaleServiceTest {
    private final ToolCatalog catalog = new ToolCatalog(ToolFixtures.definitions());
    private final Wallet wallet = new Wallet();
    private final AtomicLong price = new AtomicLong(5);
    private final GameWorld world = new GameWorld(800, 600, GameWorldConfig.DEFAULT, new Random(1),
            roach -> price.get());
    private final CollectionSystem collection = new CollectionSystem(world);
    private final SaleService sales = new SaleService(wallet, collection);

    private Corpse kill(long value) {
        price.set(value);
        var target = world.spawnRoach().orElseThrow();
        target.reposition(200, 200, 0);
        return world.killRoach(target.id(), SLIPPER, true).orElseThrow().corpse();
    }

    @Test
    void mixedPricesSurviveDroppingAndResellingRequiresNewCargo() {
        var normal = kill(5);
        var rare = kill(97);
        price.set(999);
        world.update(.25);
        collection.grab(catalog.get(TONGS), 200, 200);
        collection.dropCarried(300, 300);
        assertFalse(sales.sellCarried());
        assertEquals(0, wallet.balance());
        collection.grab(catalog.get(TONGS), 300, 300);
        assertTrue(sales.sellCarried());
        assertFalse(sales.sellCarried());
        assertEquals(normal.saleValue() + rare.saleValue(), wallet.balance());
        assertEquals(102, wallet.balance());
        assertEquals(2, world.stains().size());
        assertTrue(world.corpses().isEmpty());
    }

    @Test
    void onlySuccessfulHandoffCreditsTheSessionWallet() {
        var tools = new ToolController(new Equipment(catalog), world, wallet);
        kill(35);
        world.update(.25);
        tools.toggle(ToolCategory.COLLECTION);
        tools.press(200, 200);
        tools.release();
        assertFalse(tools.sellCarried());
        assertEquals(0, wallet.balance());
        tools.press(200, 200);
        assertTrue(tools.sellCarried());
        assertTrue(tools.activeContinuousTool().isEmpty());
        tools.release();
        assertFalse(tools.sellCarried());
        assertTrue(world.corpses().isEmpty());
        tools.clearDesktop();
        assertEquals(35, wallet.balance());
        assertEquals(0, new Wallet().balance());
    }

    @Test
    void invalidPriceDoesNotRemoveTheLivingRoach() {
        assertThrows(IllegalArgumentException.class, () -> kill(-1));
        assertEquals(1, world.roaches().size());
        assertTrue(world.corpses().isEmpty());
        assertTrue(world.stains().isEmpty());
    }

    @Test
    void batchOverflowPreservesBothCargoAndBalance() {
        var first = kill(Long.MAX_VALUE);
        var second = kill(1);
        world.update(.25);
        collection.grab(catalog.get(TONGS), 200, 200);
        assertThrows(ArithmeticException.class, sales::sellCarried);
        assertEquals(0, wallet.balance());
        assertEquals(List.of(second, first), collection.carriedCorpses());
    }

    @Test
    void balanceOverflowLeavesTheNextSaleIntact() {
        kill(Long.MAX_VALUE);
        world.update(.25);
        collection.grab(catalog.get(TWEEZERS), 200, 200);
        assertTrue(sales.sellCarried());
        var next = kill(1);
        world.update(.25);
        collection.grab(catalog.get(TWEEZERS), 200, 200);
        assertThrows(ArithmeticException.class, sales::sellCarried);
        assertEquals(Long.MAX_VALUE, wallet.balance());
        assertEquals(List.of(next), collection.carriedCorpses());
    }
}
