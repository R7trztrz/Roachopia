package com.r7trztrz.roachopia.core.economy;

import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolDefinition;
import com.r7trztrz.roachopia.core.tool.ToolFixtures;
import com.r7trztrz.roachopia.core.tool.ToolId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.r7trztrz.roachopia.core.economy.PurchaseStatus.*;
import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises purchases against real player state without a desktop or a save file.
 *
 * @author Simon Tian
 */
class PurchaseServiceTest {
    private final ToolCatalog catalog = new ToolCatalog(ToolFixtures.definitions());
    private final PlayerState player = new PlayerState(catalog);
    private final Equipment gear = player.equipment();
    private final Wallet wallet = player.wallet();
    private final PurchaseService purchases = new PurchaseService(player);

    @ParameterizedTest
    @EnumSource(ToolCategory.class)
    void exactBalanceEquipsOnlyThePurchasedSlot(ToolCategory category) {
        var before = gear.equippedTools();
        var next = gear.nextUnlock(category).orElseThrow();
        wallet.credit(next.price());
        var receipt = purchases.purchase(next.id());
        assertEquals(new PurchaseResult(next.id(), SUCCESS, next.price(), 0), receipt);
        assertTrue(receipt.successful());
        assertEquals(0, wallet.balance());
        assertTrue(gear.owns(next.id()));
        for (var slot : ToolCategory.values()) {
            assertEquals(slot == category ? next.id() : before.get(slot), gear.equipped(slot).id());
        }
    }

    @Test
    void failuresNeverSpendGrantOrChangeTheEquippedSlot() {
        assertRejected(TISSUE, ALREADY_OWNED);
        assertRejected(BRUSH, PREREQUISITE_NOT_MET);
        wallet.credit(catalog.get(SPONGE).price() - 1);
        assertRejected(SPONGE, INSUFFICIENT_FUNDS);
        wallet.credit(1000);
        assertRejected(BRUSH, PREREQUISITE_NOT_MET);
        assertThrows(NullPointerException.class, () -> purchases.purchase(null));
    }

    @Test
    void repeatedClicksAndSwitchingBackCannotBuyTheSameUpgradeTwice() {
        wallet.credit(1000);
        var first = purchases.purchase(SWATTER);
        assertTrue(first.successful());
        assertRejected(SWATTER, ALREADY_OWNED);
        assertTrue(gear.equip(SLIPPER));
        assertRejected(SWATTER, ALREADY_OWNED);
        assertTrue(purchases.purchase(ELECTRIC_SWATTER).successful());
        assertEquals(1000 - catalog.get(SWATTER).price() - catalog.get(ELECTRIC_SWATTER).price(),
                wallet.balance());
        assertEquals(1000 - first.charged(), first.balanceAfter());
    }

    @Test
    void pricesComeFromThePlayersCatalogWithoutNarrowingOrOverdraft() {
        var definitions = ToolFixtures.definitions();
        definitions.replaceAll(tool -> tool.id() == TONGS
                ? new ToolDefinition(TONGS, tool.level(), Long.MAX_VALUE, tool.spec()) : tool);
        var custom = new PlayerState(new ToolCatalog(definitions));
        var service = new PurchaseService(custom);
        custom.wallet().credit(Long.MAX_VALUE - 1);
        assertEquals(INSUFFICIENT_FUNDS, service.purchase(TONGS).status());
        assertFalse(custom.equipment().owns(TONGS));
        custom.wallet().credit(1);
        assertEquals(new PurchaseResult(TONGS, SUCCESS, Long.MAX_VALUE, 0), service.purchase(TONGS));
        assertEquals(0, wallet.balance());
        assertFalse(gear.owns(TONGS));
    }

    @Test
    void invalidAmountsCannotMintCoinsOrCreateMisleadingReceipts() {
        assertThrows(IllegalArgumentException.class, () -> wallet.tryDebit(-1));
        assertEquals(0, wallet.balance());
        assertThrows(IllegalArgumentException.class, () -> new PurchaseResult(TONGS, ALREADY_OWNED, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new PurchaseResult(TONGS, SUCCESS, 1, -1));
    }

    private void assertRejected(ToolId id, PurchaseStatus status) {
        var owned = gear.ownedTools();
        var slots = gear.equippedTools();
        long revision = gear.revision(id.category());
        long balance = wallet.balance();
        var result = purchases.purchase(id);
        assertFalse(result.successful());
        assertEquals(new PurchaseResult(id, status, 0, balance), result);
        assertEquals(balance, wallet.balance());
        assertEquals(owned, gear.ownedTools());
        assertEquals(slots, gear.equippedTools());
        assertEquals(revision, gear.revision(id.category()));
    }
}
