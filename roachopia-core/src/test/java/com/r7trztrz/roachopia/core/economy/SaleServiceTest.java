package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.collection.CollectionSystem;
import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.entity.DustCanister;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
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

    private DustCanister seal(long... prices) {
        var bodies = Arrays.stream(prices).mapToObj(this::kill).toList();
        world.update(.25);
        bodies.forEach(body -> world.collectCorpse(body.id()).orElseThrow());
        var can = DustCanister.eject(200, 200, bodies);
        world.addCanister(can);
        return can;
    }

    @Test
    void draggingByTheRimCannotStrandTheCanisterOutsideTheWorld() {
        var can = seal(5);
        assertTrue(collection.beginDrag(220, 225, 23, 29, 0));
        collection.dropCanister(1, 1);
        assertEquals(0, can.x());
        assertEquals(0, can.y());
        assertTrue(collection.beginDrag(5, 5, 23, 29, 0));
    }

    @Test
    void topmostCanisterKeepsItsGripOffsetAndSellsOnlyOnce() {
        var lower = seal(5);
        var upper = seal(5, 97);
        var tools = new ToolController(new Equipment(catalog), world, wallet);
        assertTrue(tools.beginCanisterDrag(210, 190, 23, 29, 0));
        assertFalse(tools.beginCanisterDrag(200, 200, 23, 29, 0));
        tools.moveTo(310, 240);
        var drag = tools.canisterDrag().orElseThrow();
        assertEquals(upper.id(), drag.id());
        assertEquals(300, drag.x());
        assertEquals(250, drag.y());
        assertEquals(200, upper.x());
        tools.dropCanister();
        tools.release();
        assertEquals(300, upper.x());
        assertEquals(250, upper.y());
        assertFalse(tools.sellCanister());
        assertTrue(tools.beginCanisterDrag(300, 250, 23, 29, 0));
        assertTrue(tools.sellCanister());
        assertFalse(tools.sellCanister());
        tools.release();
        assertEquals(102, wallet.balance());
        assertEquals(List.of(lower), world.canisters());
    }

    @Test
    void canisterGestureCannotStealCargoOrSurviveCancellation() {
        var can = seal(13);
        var tools = new ToolController(new Equipment(catalog), world, wallet);
        for (var slot : List.of(ToolCategory.COMBAT, ToolCategory.CLEANING)) {
            tools.toggle(slot);
            assertFalse(tools.beginCanisterDrag(200, 200, 23, 29, 0));
        }
        tools.toggle(ToolCategory.COLLECTION);
        kill(5);
        world.update(.25);
        assertTrue(tools.press(200, 200));
        assertFalse(tools.beginCanisterDrag(200, 200, 23, 29, 0));
        tools.release();
        assertTrue(tools.beginCanisterDrag(200, 200, 23, 29, 0));
        tools.moveTo(400, 300);
        tools.putAway();
        assertEquals(200, can.x());
        assertFalse(tools.sellCanister());
        assertTrue(tools.beginCanisterDrag(200, 200, 23, 29, 0));
        tools.clearDesktop();
        tools.release();
        assertTrue(world.canisters().isEmpty());
        assertFalse(tools.sellCanister());
        assertEquals(0, wallet.balance());
    }

    @Test
    void failedCreditAndRemovedCanisterCannotConsumeOrDuplicateValue() {
        var can = seal(12);
        wallet.credit(Long.MAX_VALUE - 10);
        assertTrue(collection.beginDrag(200, 200, 23, 29, 0));
        assertThrows(ArithmeticException.class, sales::sellCanister);
        assertEquals(List.of(can), world.canisters());
        world.collectCanister(can.id()).orElseThrow();
        assertTrue(sales.sellCanister().isEmpty());
        assertEquals(Long.MAX_VALUE - 10, wallet.balance());
    }

    @Test
    void mixedPricesSurviveDroppingAndResellingRequiresNewCargo() {
        var normal = kill(5);
        var rare = kill(97);
        price.set(999);
        world.update(.25);
        collection.grab(catalog.get(TONGS), 200, 200);
        collection.dropCarried(300, 300);
        assertTrue(sales.sellCarried().isEmpty());
        assertEquals(0, wallet.balance());
        collection.grab(catalog.get(TONGS), 300, 300);
        assertEquals(new SaleResult(2, 102, SaleResult.Source.CARRIED), sales.sellCarried().orElseThrow());
        assertTrue(sales.sellCarried().isEmpty());
        assertEquals(normal.saleValue() + rare.saleValue(), wallet.balance());
        assertEquals(102, wallet.balance());
        assertEquals(2, world.stains().size());
        assertTrue(world.corpses().isEmpty());
    }

    @Test
    void receiptsReportOnlySuccessfulTransfersAndNeverBalanceChanges() {
        var gear = new Equipment(catalog);
        var tools = new ToolController(gear, world, wallet);
        var receipts = new java.util.ArrayList<SaleResult>();
        tools.onSale(receipts::add);
        wallet.credit(500);
        seal(11, 22);
        assertTrue(tools.beginCanisterDrag(200, 200, 23, 29, 0));
        assertTrue(tools.sellCanister());
        assertFalse(tools.sellCanister());
        for (var id : List.of(TONGS, SCOOP, HAND_VACUUM)) {
            gear.unlock(id);
        }
        tools.toggle(ToolCategory.COLLECTION);
        kill(17);
        world.update(.25);
        tools.press(200, 200);
        assertTrue(tools.sellVacuum());
        assertFalse(tools.sellVacuum());
        assertEquals(List.of(new SaleResult(2, 33, SaleResult.Source.CANISTER),
                new SaleResult(1, 17, SaleResult.Source.VACUUM)), receipts);
        assertEquals(550, wallet.balance());
    }

    @Test
    void rebuildingTheWorldKeepsOnlyPlayerOwnedProgress() {
        var player = new PlayerState(catalog);
        for (var id : List.of(TONGS, SCOOP, HAND_VACUUM)) {
            player.equipment().unlock(id);
        }
        var first = new ToolController(player, world, ignored -> {});
        first.toggle(ToolCategory.COLLECTION);
        var body = kill(63);
        world.update(.25);
        first.press(200, 200);
        first.clearDesktop();
        var second = new ToolController(player, new GameWorld(640, 480), ignored -> {});
        assertTrue(second.selectedTool().isEmpty());
        assertEquals(List.of(body), player.vacuums().contents(HAND_VACUUM));
        second.toggle(ToolCategory.COLLECTION);
        assertTrue(second.sellVacuum());
        assertEquals(63, player.wallet().balance());
        assertTrue(first.vacuumLoad(HAND_VACUUM).isEmpty());
        var separate = new PlayerState(catalog);
        assertEquals(0, separate.wallet().balance());
        assertFalse(separate.equipment().owns(HAND_VACUUM));
    }

    @Test
    void sandboxResetCannotChangeTheNormalPlayer() {
        var normal = new PlayerState(catalog);
        normal.wallet().credit(9);
        var sandbox = new DeveloperProgress(catalog);
        var test = sandbox.player();
        assertEquals(15, test.equipment().ownedTools().size());
        assertEquals(TWEEZERS, test.equipment().equipped(ToolCategory.COLLECTION).id());
        test.equipment().equip(POWER_VACUUM);
        var controller = new ToolController(test, world, ignored -> {});
        controller.toggle(ToolCategory.COLLECTION);
        kill(11);
        world.update(.25);
        controller.press(200, 200);
        assertEquals(1, test.vacuums().contents(POWER_VACUUM).size());
        sandbox.addCoins(1000);
        sandbox.reset();
        assertEquals(0, test.wallet().balance());
        assertTrue(test.vacuums().contents(POWER_VACUUM).isEmpty());
        assertEquals(3, test.equipment().ownedTools().size());
        sandbox.unlockAll();
        assertEquals(15, test.equipment().ownedTools().size());
        assertEquals(9, normal.wallet().balance());
        assertEquals(3, normal.equipment().ownedTools().size());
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
        assertTrue(sales.sellCarried().isPresent());
        var next = kill(1);
        world.update(.25);
        collection.grab(catalog.get(TWEEZERS), 200, 200);
        assertThrows(ArithmeticException.class, sales::sellCarried);
        assertEquals(Long.MAX_VALUE, wallet.balance());
        assertEquals(List.of(next), collection.carriedCorpses());
    }
}
