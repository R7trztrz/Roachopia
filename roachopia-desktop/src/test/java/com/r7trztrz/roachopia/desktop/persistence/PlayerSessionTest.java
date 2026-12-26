package com.r7trztrz.roachopia.desktop.persistence;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.r7trztrz.roachopia.core.economy.PurchaseService;
import com.r7trztrz.roachopia.core.tool.ToolCatalog;
import com.r7trztrz.roachopia.core.tool.ToolCategory;
import com.r7trztrz.roachopia.core.tool.ToolController;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import com.r7trztrz.roachopia.desktop.config.ToolCatalogLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Random;
import java.util.function.BooleanSupplier;

import static com.r7trztrz.roachopia.core.tool.ToolId.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Drives the save clock independently of JavaFX, using real temporary player slots.
 *
 * @author Simon Tian
 */
class PlayerSessionTest {
    private static final long SECOND = 1_000_000_000L;
    @TempDir Path root;
    private Path file;
    private ToolCatalog catalog;
    private final ArrayList<IOException> events = new ArrayList<>();

    @BeforeEach
    void setup() throws IOException {
        catalog = ToolCatalogLoader.load();
        file = root.resolve("saves/dev/player.json");
    }

    private PlayerSession open(boolean dev) throws IOException {
        return PlayerSession.open(root, dev, catalog, () -> fail("Unexpected recovery"), events::add).orElseThrow();
    }

    @Test
    void lockCoversRecoveryAndBothModesCanRunAtOnce() throws Exception {
        try (var dev = open(true); var normal = open(false)) {
            assertThrows(PlayerSession.BusyException.class, () -> open(true));
            assertThrows(PlayerSession.BusyException.class, () -> open(false));
            assertTrue(normal.sandbox().isEmpty());
            assertNotEquals(normal.player().playerId(), dev.player().playerId());
            dev.sandbox().orElseThrow().addCoins(1000);
        }
        try (var normal = open(false); var dev = open(true)) {
            assertEquals(0, normal.player().wallet().balance());
            assertEquals(1000, dev.player().wallet().balance());
        }
    }

    @Test
    void cancellationAndIncompatibleVersionsReleaseTheSlot() throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "broken");
        assertTrue(PlayerSession.open(root, true, catalog, () -> {
            assertThrows(PlayerSession.BusyException.class, () -> open(true));
            return false;
        }, events::add).isEmpty());
        assertEquals("broken", Files.readString(file));
        Files.writeString(file, "{\"schemaVersion\":2}");
        assertThrows(SaveMigration.UnsupportedVersionException.class, () -> open(true));
        Files.writeString(file, "broken");
        try (var session = PlayerSession.open(root, true, catalog, () -> true, events::add).orElseThrow()) {
            assertFalse(session.recovered());
        }
        Files.writeString(file, "broken");
        try (var restored = open(true)) {
            assertTrue(restored.recovered());
        }
    }

    @Test
    void purchaseBypassesDebounceAndExitFlushesChangesAfterSubmission() throws Exception {
        try (var session = open(true)) {
            var dev = session.sandbox().orElseThrow();
            dev.reset();
            dev.addCoins(1000);
            assertTrue(new PurchaseService(session.player()).purchase(SPONGE).successful());
            session.tick(0);
            dev.addCoins(1);
            session.player().equipment().equip(TISSUE);
        }
        var previous = new JsonMapper().readValue(file.resolveSibling("player.json.bak").toFile(), PlayerSave.class);
        assertEquals(600, previous.wallet().balance());
        assertEquals(SPONGE, previous.equipment().equipped().get(ToolCategory.CLEANING));
        try (var session = open(true)) {
            assertEquals(601, session.player().wallet().balance());
            assertEquals(4, session.player().equipment().ownedTools().size());
            assertEquals(TISSUE, session.player().equipment().equipped(ToolCategory.CLEANING).id());
        }
    }

    @Test
    void equipmentDebouncesUntilOneQuietSecond() throws Exception {
        try (var s = open(true)) {
            var gear = s.player().equipment();
            gear.equip(SPONGE);
            s.tick(0);
            gear.equip(BRUSH);
            s.tick(SECOND / 2);
            s.tick(SECOND);
            s.tick(SECOND + SECOND / 2);
            awaitTool(BRUSH);
        }
        var previous = new JsonMapper().readValue(file.resolveSibling("player.json.bak").toFile(), PlayerSave.class);
        assertEquals(TISSUE, previous.equipment().equipped().get(ToolCategory.CLEANING));
    }

    @Test
    void continuousChangesCannotPostponeSavingPastFiveSeconds() throws Exception {
        try (var s = open(true)) {
            for (int i = 0; i <= 10; i++) {
                s.player().equipment().equip(i % 2 == 0 ? SPONGE : BRUSH);
                s.tick(i * SECOND / 2);
            }
            awaitTool(SPONGE);
        }
    }

    private void awaitTool(ToolId expected) throws Exception {
        var json = new JsonMapper();
        await(() -> {
            try {
                var save = json.readValue(Files.readAllBytes(file), PlayerSave.class);
                return save.equipment().equipped().get(ToolCategory.CLEANING) == expected;
            } catch (IOException error) {
                throw new AssertionError(error);
            }
        });
    }

    @Test
    void intakeAloneTriggersSavingAndResetClearsCargoAcrossSessions() throws Exception {
        try (var s = open(true)) {
            s.player().equipment().equip(HAND_VACUUM);
        }
        try (var s = open(true)) {
            var world = new GameWorld(800, 600, GameWorldConfig.DEFAULT, new Random(1));
            var tools = new ToolController(s.player(), world, ignored -> {});
            tools.toggle(ToolCategory.COLLECTION);
            var target = world.spawnRoach().orElseThrow();
            target.reposition(150, 140, 57);
            world.killRoach(target.id(), ELECTRIC_SWATTER, true).orElseThrow();
            world.update(.25);
            assertTrue(tools.press(150, 140));
            tools.release();
            s.tick(0);
            s.tick(SECOND);
            await(() -> {
                try {
                    return Files.readString(file).contains(target.id().toString());
                } catch (IOException error) {
                    throw new AssertionError(error);
                }
            });
        }
        try (var s = open(true)) {
            assertEquals(1, s.player().vacuums().contents(HAND_VACUUM).size());
            s.sandbox().orElseThrow().reset();
        }
        try (var s = open(true)) {
            assertTrue(s.player().vacuums().contents(HAND_VACUUM).isEmpty());
            assertEquals(3, s.player().equipment().ownedTools().size());
        }
    }

    @Test
    void failedWritesRetryAndClearTheWarning() throws Exception {
        try (var s = open(true)) {
            var backup = file.resolveSibling("player.json.bak");
            Files.delete(backup);
            Files.createDirectory(backup);
            s.sandbox().orElseThrow().addCoins(1);
            s.tick(0);
            await(() -> {
                s.tick(1);
                return !events.isEmpty();
            });
            assertNotNull(events.get(0));
            Files.delete(backup);
            s.tick(SECOND + 1);
            await(() -> {
                s.tick(SECOND + 2);
                return events.size() == 2;
            });
            assertNull(events.get(1));
        }
        try (var s = open(true)) {
            assertEquals(1, s.player().wallet().balance());
        }
    }

    @Test
    void anotherJvmCannotLockTheSameFileUntilShutdown() throws Exception {
        try (var session = open(true)) {
            assertEquals(23, probeLock());
        }
        assertEquals(0, probeLock());
    }

    private int probeLock() throws Exception {
        var executable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var classes = Path.of(LockProbe.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var child = new ProcessBuilder(executable, "-cp", classes.toString(), LockProbe.class.getName(),
                file.resolveSibling("player.lock").toString()).start();
        try {
            assertTrue(child.waitFor(10, java.util.concurrent.TimeUnit.SECONDS));
            return child.exitValue();
        } finally {
            child.destroy();
        }
    }

    /**
     * Runs in a separate JVM so the same-process overlapping lock check cannot mask a missing OS lock.
     *
     * @author Simon Tian
     */
    public static final class LockProbe {
        public static void main(String[] args) throws IOException {
            try (var channel = java.nio.channels.FileChannel.open(Path.of(args[0]), java.nio.file.StandardOpenOption.WRITE);
                 var held = channel.tryLock()) {
                if (held == null) {
                    System.exit(23);
                }
            }
        }
    }

    @Test
    void matchingCreditAndPurchaseStillScheduleAnImmediateWrite() throws Exception {
        try (var s = open(true)) {
            s.sandbox().orElseThrow().reset();
        }
        try (var s = open(true)) {
            s.sandbox().orElseThrow().addCoins(400);
            assertTrue(new PurchaseService(s.player()).purchase(SPONGE).successful());
            assertEquals(0, s.player().wallet().balance());
            s.tick(0);
            // A later change is flushed on close. Only an immediate transaction snapshot
            // can put the already equipped sponge in the previous generation.
            s.sandbox().orElseThrow().addCoins(1);
        }
        var json = new JsonMapper();
        var previous = json.readValue(file.resolveSibling("player.json.bak").toFile(), PlayerSave.class);
        var latest = json.readValue(file.toFile(), PlayerSave.class);
        assertEquals(0, previous.wallet().balance());
        assertEquals(SPONGE, previous.equipment().equipped().get(ToolCategory.CLEANING));
        assertEquals(1, latest.wallet().balance());
        assertEquals(SPONGE, latest.equipment().equipped().get(ToolCategory.CLEANING));
    }

    private void await(BooleanSupplier condition) throws InterruptedException {
        long start = System.nanoTime();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() - start < 5 * SECOND, "Timed out waiting for background save");
            Thread.sleep(10);
        }
    }
}
