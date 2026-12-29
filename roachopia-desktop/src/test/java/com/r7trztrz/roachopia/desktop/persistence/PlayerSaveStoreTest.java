package com.r7trztrz.roachopia.desktop.persistence;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.r7trztrz.roachopia.core.economy.DeveloperProgress;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import com.r7trztrz.roachopia.desktop.persistence.PlayerSaveStore.RecoveryRequiredException;
import com.r7trztrz.roachopia.desktop.persistence.PlayerSaveStore.Source;
import com.r7trztrz.roachopia.desktop.persistence.SaveMigration.UnsupportedVersionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs real file operations in an isolated installation, including interrupted and corrupt slots.
 *
 * @author Simon Tian
 */
class PlayerSaveStoreTest {
    @TempDir
    Path root;
    private ToolCatalog catalog;
    private PlayerSaveStore store;
    private Path main;
    private Path backup;

    @BeforeEach
    void setup() throws IOException {
        catalog = ToolCatalogLoader.load();
        store = new PlayerSaveStore(root, false, catalog);
        main = root.resolve("saves/player.json");
        backup = root.resolve("saves/player.json.bak");
    }

    private PlayerSave balance(PlayerSave save, long amount) {
        return new PlayerSave(save.schemaVersion(), save.playerId(), save.createdAt(), save.updatedAt(),
                new PlayerSave.Funds(amount), save.equipment(), save.vacuumStorage());
    }

    @Test
    void firstStartIsIsolatedAndDeveloperResetSurvivesRestart() throws IOException {
        var first = store.loadOrCreate();
        assertEquals(Source.NEW, first.source());
        assertEquals(3, first.save().equipment().owned().size());
        assertArrayEquals(Files.readAllBytes(main), Files.readAllBytes(backup));
        assertFalse(Files.exists(root.resolve("saves/dev")));
        var dev = new PlayerSaveStore(root, true, catalog);
        var start = dev.loadOrCreate().save();
        assertEquals(15, start.equipment().owned().size());
        assertNotEquals(first.save().playerId(), start.playerId());
        var reset = new PlayerSave(PlayerSave.VERSION, start.playerId(), start.createdAt(), start.updatedAt(),
                new PlayerSave.Funds(58), first.save().equipment(), start.vacuumStorage());
        dev.save(reset);
        assertEquals(reset, new PlayerSaveStore(root, true, catalog).loadOrCreate().save());
        assertTrue(Files.exists(root.resolve("saves/dev/player.json.bak")));
        assertEquals(first.save(), store.loadOrCreate().save());
    }

    @Test
    void loadingLegacyProgressDefersUpgradeAndKeepsOriginalBackupBytes() throws IOException {
        var current = store.loadOrCreate().save();
        var json = new JsonMapper();
        ObjectNode legacy = json.valueToTree(current);
        legacy.put("schemaVersion", 1);
        var original = json.writeValueAsBytes(legacy);
        Files.write(main, original);
        Files.write(backup, original);

        var loaded = store.loadOrCreate();
        assertEquals(Source.PRIMARY, loaded.source());
        assertEquals(current, loaded.save());
        assertArrayEquals(original, Files.readAllBytes(main));
        store.save(balance(loaded.save(), 5));
        assertEquals(2, json.readTree(Files.readAllBytes(main)).path("schemaVersion").asInt());
        assertArrayEquals(original, Files.readAllBytes(backup));

        Files.writeString(main, "broken");
        var recovered = store.loadOrCreate();
        assertEquals(Source.BACKUP, recovered.source());
        assertEquals(current, recovered.save());
        assertArrayEquals(original, Files.readAllBytes(main));
    }

    @Test
    void rotatesLastValidGenerationAndRecoversADeletedPrimary() throws IOException {
        var fresh = store.loadOrCreate().save();
        var previous = balance(fresh, 85);
        store.save(previous);
        var bytes = Files.readAllBytes(main);
        store.save(balance(fresh, 123));
        assertArrayEquals(bytes, Files.readAllBytes(backup));
        assertEquals(123, store.loadOrCreate().save().wallet().balance());
        Files.delete(main);
        assertEquals(new PlayerSaveStore.Loaded(previous, Source.BACKUP), store.loadOrCreate());
        assertArrayEquals(bytes, Files.readAllBytes(main));
        assertEquals(Source.PRIMARY, store.loadOrCreate().source());
        assertNoTempFiles();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "null", "[]", "{\"schemaVersion\":1}", "{\"schemaVersion\":\"1\"}"})
    void recoversInvalidDataWithoutErasingEvidence(String broken) throws IOException {
        var first = store.loadOrCreate().save();
        Files.writeString(main, broken);
        var recovered = store.loadOrCreate();
        assertEquals(Source.BACKUP, recovered.source());
        assertEquals(first, recovered.save());
        assertEquals(broken, archived("player.json"));
        assertArrayEquals(Files.readAllBytes(backup), Files.readAllBytes(main));
        assertNoTempFiles();
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1.5", "\"1\"", "null", "0,\"balance\":12"})
    void strictParsingAndDomainValidationPrecedePublication(String number) throws IOException {
        var save = store.loadOrCreate().save();
        String broken = Files.readString(main).replaceFirst("\"balance\"\\s*:\\s*0", "\"balance\":" + number);
        assertNotEquals(Files.readString(main), broken);
        Files.writeString(main, broken);
        assertThrows(IOException.class, () -> store.save(save));
        assertEquals(broken, Files.readString(main));
        assertEquals(Source.BACKUP, store.loadOrCreate().source());
    }

    @Test
    void confirmationIsRequiredAndBothOriginalsAreArchivedExactly() throws IOException {
        store.loadOrCreate();
        Files.writeString(main, "broken primary");
        Files.writeString(backup, "broken backup");
        var error = assertThrows(RecoveryRequiredException.class, store::loadOrCreate);
        assertEquals(2, error.getSuppressed().length);
        assertEquals("broken primary", Files.readString(main));
        assertEquals("broken backup", Files.readString(backup));
        var replacement = store.createAfterConfirmation();
        assertEquals(Source.NEW, replacement.source());
        assertEquals("broken primary", archived("player.json"));
        assertEquals("broken backup", archived("player.json.bak"));
        assertEquals(replacement.save(), store.loadOrCreate().save());
        assertThrows(IOException.class, store::createAfterConfirmation);
        assertNoTempFiles();
    }

    @Test
    void missingMainAndBrokenBackupCannotMasqueradeAsANewGame() throws IOException {
        store.loadOrCreate();
        Files.delete(main);
        Files.writeString(backup, "broken");
        assertThrows(RecoveryRequiredException.class, store::loadOrCreate);
        assertFalse(Files.exists(main));
        assertEquals("broken", Files.readString(backup));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "3", "999999999999999999999"})
    void incompatiblePrimaryIsNeverDowngradedOrOverwritten(String version) throws IOException {
        var save = store.loadOrCreate().save();
        String data = "{\"futureField\":true,\"schemaVersion\":" + version + "}";
        Files.writeString(main, data);
        assertThrows(UnsupportedVersionException.class, store::loadOrCreate);
        assertThrows(UnsupportedVersionException.class, () -> store.save(save));
        assertThrows(UnsupportedVersionException.class, store::createAfterConfirmation);
        assertEquals(data, Files.readString(main));
    }

    @Test
    void incompatibleBackupBlocksRotationEvenWhenPrimaryIsValid() throws IOException {
        var save = store.loadOrCreate().save();
        String data = "{\"schemaVersion\":3}";
        Files.writeString(backup, data);
        assertThrows(UnsupportedVersionException.class, () -> store.save(balance(save, 10)));
        assertEquals(save, store.loadOrCreate().save());
        assertEquals(data, Files.readString(backup));
        Files.delete(main);
        assertThrows(UnsupportedVersionException.class, store::loadOrCreate);
    }

    @Test
    void rejectedSnapshotsAndBackupIoFailureLeaveThePrimaryIntact() throws IOException {
        var save = store.loadOrCreate().save();
        var bytes = Files.readAllBytes(main);
        assertThrows(IOException.class, () -> store.save(balance(save, -1)));
        var foreign = new PlayerSaveMapper(catalog).snapshot(new DeveloperProgress(catalog).player(), Instant.now());
        assertThrows(IOException.class, () -> store.save(foreign));
        assertArrayEquals(bytes, Files.readAllBytes(backup));
        Files.delete(backup);
        Files.createDirectory(backup);
        assertThrows(IOException.class, () -> store.save(balance(save, 10)));
        assertArrayEquals(bytes, Files.readAllBytes(main));
        assertTrue(Files.isDirectory(backup));
        assertNoTempFiles();
    }

    @Test
    void migratesOneVersionAtATimeWithoutChangingTheSourceDocument() throws IOException {
        var input = new JsonMapper().createObjectNode().put("schemaVersion", 1);
        var output = SaveMigration.migrate(input, 3, Map.of(
                1, node -> ((ObjectNode) node).put("schemaVersion", 2).put("amount", 7),
                2, node -> ((ObjectNode) node).put("schemaVersion", 3).put("total", node.get("amount").asInt())));
        assertEquals(7, output.get("total").asInt());
        assertEquals(1, input.get("schemaVersion").asInt());
        assertFalse(input.has("amount"));
        assertThrows(UnsupportedVersionException.class, () -> SaveMigration.migrate(input, 2, Map.of()));
        assertThrows(UnsupportedVersionException.class, () -> SaveMigration.migrate(input, 2, Map.of(1, node -> node)));
    }

    private String archived(String name) throws IOException {
        try (var files = Files.list(main.getParent())) {
            var copies = files.filter(path -> path.getFileName().toString().startsWith(name + ".corrupt-")).toList();
            assertEquals(1, copies.size());
            return Files.readString(copies.get(0));
        }
    }

    private void assertNoTempFiles() throws IOException {
        try (var files = Files.list(main.getParent())) {
            assertFalse(files.anyMatch(path -> path.getFileName().toString().endsWith(".tmp")));
        }
    }
}
