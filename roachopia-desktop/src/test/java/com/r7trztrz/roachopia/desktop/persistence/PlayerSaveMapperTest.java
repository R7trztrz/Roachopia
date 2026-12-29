package com.r7trztrz.roachopia.desktop.persistence;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.economy.PurchaseService;
import com.r7trztrz.roachopia.core.entity.CorpseAppearance;
import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;
import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;
import com.r7trztrz.roachopia.core.roach.RoachAppearance;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the versioned wire format entirely in memory, without application startup or disk access.
 *
 * @author Simon Tian
 */
class PlayerSaveMapperTest {
    private final ToolCatalog catalog = ToolCatalogLoader.load();
    private final PlayerSaveMapper mapper = new PlayerSaveMapper(catalog);
    private final JsonMapper json = new JsonMapper();

    PlayerSaveMapperTest() throws IOException {
    }

    @Test
    void roundTripRetainsOwnershipAndLowerLevelSelectionWithoutSharingLiveState() throws Exception {
        var sandbox = new DeveloperProgress(catalog);
        sandbox.reset();
        sandbox.addCoins(1000);
        var player = sandbox.player();
        assertTrue(new PurchaseService(player).purchase(SPONGE).successful());
        assertTrue(player.equipment().equip(TISSUE));
        var now = player.createdAt().plusSeconds(90);
        var save = mapper.snapshot(player, now);
        sandbox.unlockAll();
        sandbox.addCoins(500);
        var restored = mapper.restore(json.readValue(json.writeValueAsBytes(save), PlayerSave.class));
        assertEquals(player.playerId(), restored.playerId());
        assertEquals(player.createdAt(), restored.createdAt());
        assertEquals(600, restored.wallet().balance());
        assertEquals(4, restored.equipment().ownedTools().size());
        assertEquals(TISSUE, restored.equipment().equipped(ToolCategory.CLEANING).id());
        assertEquals(BRUSH, restored.equipment().nextUnlock(ToolCategory.CLEANING).orElseThrow().id());
        assertEquals(save, mapper.snapshot(restored, now));
        assertEquals(1100, player.wallet().balance());
    }

    @Test
    void cargoKeepsDeathPosesAndPricesAcrossWorldClocks() throws Exception {
        var player = new DeveloperProgress(catalog).player();
        var world = new GameWorld(800, 600, GameWorldConfig.DEFAULT, new Random(1),
                roach -> roach.x() < 300 ? 43 : 17);
        var tools = new ToolController(player, world, ignored -> {});
        world.update(123);
        tools.toggle(ToolCategory.COLLECTION);
        var data = new LiveEventMetadata(LivePlatform.BILIBILI, "private-room", Optional.of("private-message"),
                LiveUser.identified("uid:123", "private-name"), Instant.EPOCH, Instant.EPOCH);
        var chat = SpawnOrigin.from(new DanmakuEvent(data, "private-text"));
        var anonymous = new SpawnOrigin(SpawnOrigin.Trigger.GIFT, Optional.of(LivePlatform.SIMULATOR), Optional.empty());
        for (var vacuum : List.of(HAND_VACUUM, POWER_VACUUM)) {
            player.equipment().equip(vacuum);
            boolean hand = vacuum == HAND_VACUUM;
            var target = world.spawnRoach(hand ? chat : anonymous).orElseThrow();
            target.reposition(hand ? 150 : 450, 140, 57);
            world.killRoach(target.id(), ELECTRIC_SWATTER, hand).orElseThrow();
            world.update(.25);
            assertTrue(tools.press(target.x(), target.y()));
            tools.release();
        }
        var save = mapper.snapshot(player, Instant.now());
        var encoded = json.writeValueAsString(save);
        assertFalse(encoded.contains("deathTimeSeconds"));
        assertFalse(encoded.contains("stains"));
        assertFalse(encoded.contains("canisters"));
        assertFalse(encoded.contains("private-"));
        var codec = new PlayerSaveCodec(catalog);
        var restored = mapper.restore(codec.decode(codec.encode(save)));
        var hand = restored.vacuums().contents(HAND_VACUUM).get(0);
        assertEquals(CorpseAppearance.FLATTENED, hand.corpseAppearance());
        assertEquals(player.vacuums().contents(HAND_VACUUM).get(0).id(), hand.id());
        assertEquals(57, hand.heading());
        assertEquals(chat, hand.origin());
        assertEquals(CorpseAppearance.CHARRED, restored.vacuums().contents(POWER_VACUUM).get(0).corpseAppearance());

        var nextWorld = new GameWorld(640, 480);
        var next = new ToolController(restored, nextWorld, ignored -> {});
        assertTrue(next.selectedTool().isEmpty());
        next.toggle(ToolCategory.COLLECTION);
        next.moveTo(220, 200);
        assertTrue(next.ejectCanister());
        assertEquals(17, nextWorld.canisters().get(0).totalSaleValue());
        assertEquals(anonymous, nextWorld.canisters().get(0).contents().get(0).origin());
        assertTrue(restored.equipment().equip(HAND_VACUUM));
        assertTrue(next.sellVacuum());
        assertFalse(next.sellVacuum());
        assertEquals(43, restored.wallet().balance());
        assertEquals(0, nextWorld.gameTimeSeconds());
        assertEquals(1, save.vacuumStorage().get(HAND_VACUUM).size());
        assertEquals(1, player.vacuums().contents(POWER_VACUUM).size());
    }

    @Test
    void migratesOldCargoWithoutInventingAnOwnerOrAcceptingMissingV2Fields() throws Exception {
        var source = mapper.snapshot(new DeveloperProgress(catalog).player(), Instant.now());
        ObjectNode tree = json.valueToTree(source);
        tree.put("schemaVersion", 1);
        var id = UUID.randomUUID();
        var load = (ArrayNode) tree.path("vacuumStorage").path(HAND_VACUUM.name());
        var body = load.addObject().put("id", id.toString()).put("heading", 42)
                .put("killingTool", "INSECTICIDE").put("splattered", false).put("saleValue", 81);
        body.set("appearance", json.valueToTree(RoachAppearance.DEFAULT));
        var codec = new PlayerSaveCodec(catalog);
        var migrated = codec.decode(json.writeValueAsBytes(tree));
        assertEquals(PlayerSave.VERSION, migrated.schemaVersion());
        var restored = mapper.restore(codec.decode(codec.encode(migrated)));
        var cargo = restored.vacuums().contents(HAND_VACUUM).get(0);
        assertEquals(id, cargo.id());
        assertEquals(81, cargo.saleValue());
        assertEquals(SpawnOrigin.UNKNOWN, cargo.origin());
        assertEquals(source.playerId(), restored.playerId());
        assertFalse(body.has("origin"));

        tree.put("schemaVersion", 2);
        assertThrows(IOException.class, () -> codec.decode(json.writeValueAsBytes(tree)));
        body.putObject("origin").put("trigger", "INITIAL").put("platform", "").put("userId", "uid:42");
        assertThrows(IOException.class, () -> codec.decode(json.writeValueAsBytes(tree)));
        tree.put("schemaVersion", 1);
        assertThrows(IOException.class, () -> codec.decode(json.writeValueAsBytes(tree)));
    }

    @Test
    void copiesNestedListsAndPreservesVariantArtwork() {
        var source = mapper.snapshot(new DeveloperProgress(catalog).player(), Instant.now());
        var look = new RoachAppearance("test:head", "test:body", "test:red-wings", "test:legs");
        var bodies = new ArrayList<PlayerSave.StoredBody>();
        bodies.add(new PlayerSave.StoredBody(UUID.randomUUID(), 83, look, INSECTICIDE, false, 99,
                new PlayerSave.StoredOrigin(SpawnOrigin.Trigger.INITIAL, "", "")));
        var slots = new EnumMap<>(source.vacuumStorage());
        slots.put(HAND_VACUUM, bodies);
        var save = new PlayerSave(PlayerSave.VERSION, source.playerId(), source.createdAt(), source.updatedAt(),
                source.wallet(), source.equipment(), slots);
        bodies.clear();
        slots.clear();
        assertThrows(UnsupportedOperationException.class, () -> save.vacuumStorage().clear());
        assertThrows(UnsupportedOperationException.class, () -> save.vacuumStorage().get(HAND_VACUUM).clear());
        assertThrows(UnsupportedOperationException.class, () -> save.equipment().owned().clear());
        assertThrows(UnsupportedOperationException.class, () -> save.equipment().equipped().clear());
        var restored = mapper.restore(save);
        assertEquals(look, restored.vacuums().contents(HAND_VACUUM).get(0).appearance());
    }

    @Test
    void rejectsMalformedSnapshotsWithoutChangingTheCurrentPlayer() {
        var player = new DeveloperProgress(catalog).player();
        var now = player.createdAt().plusSeconds(10);
        var save = mapper.snapshot(player, now);
        var id = save.playerId();
        var start = save.createdAt();
        var end = save.updatedAt();
        var gear = save.equipment();
        var wallet = save.wallet();
        var loads = save.vacuumStorage();
        var duplicate = new ArrayList<>(gear.owned());
        duplicate.add(SLIPPER);
        var invalidBody = new PlayerSave.StoredBody(UUID.randomUUID(), 0, RoachAppearance.DEFAULT, SLIPPER, false, 1,
                new PlayerSave.StoredOrigin(SpawnOrigin.Trigger.MANUAL, "", ""));
        for (var invalid : List.of(
                new PlayerSave(PlayerSave.VERSION + 1, id, start, end, wallet, gear, loads),
                new PlayerSave(PlayerSave.VERSION, id, "invalid", end, wallet, gear, loads),
                new PlayerSave(PlayerSave.VERSION, id, end, start, wallet, gear, loads),
                new PlayerSave(PlayerSave.VERSION, id, start, end, new PlayerSave.Funds(-1), gear, loads),
                new PlayerSave(PlayerSave.VERSION, id, start, end, wallet, new PlayerSave.Gear(duplicate, gear.equipped()), loads),
                new PlayerSave(PlayerSave.VERSION, id, start, end, wallet, gear, Map.of()),
                new PlayerSave(PlayerSave.VERSION, id, start, end, wallet, gear,
                        Map.of(HAND_VACUUM, List.of(invalidBody), POWER_VACUUM, List.of())))) {
            assertThrows(IllegalArgumentException.class, () -> mapper.restore(invalid));
            assertEquals(save, mapper.snapshot(player, now));
        }
    }
}
