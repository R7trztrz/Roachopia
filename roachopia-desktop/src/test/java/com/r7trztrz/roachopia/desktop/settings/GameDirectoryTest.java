package com.r7trztrz.roachopia.desktop.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies development and portable layouts without writing to the installed game.
 *
 * @author Simon Tian
 */
class GameDirectoryTest {
    @Test
    void resolvesTheActualReactorRoot() {
        assertTrue(Files.isRegularFile(GameDirectory.root().resolve("roachopia-desktop/pom.xml")));
    }

    @Test
    void ideAndMavenLaunchesShareOneRoot(@TempDir Path project) throws IOException {
        Files.createFile(project.resolve("pom.xml"));
        for (String module : new String[]{"roachopia-app", "roachopia-desktop"}) {
            Files.createFile(Files.createDirectory(project.resolve(module)).resolve("pom.xml"));
        }
        Path target = Files.createDirectories(project.resolve("roachopia-desktop/target"));
        assertEquals(project, GameDirectory.fromCodeLocation(Files.createDirectory(target.resolve("classes"))));
        assertEquals(project, GameDirectory.fromCodeLocation(target.resolve("desktop.jar")));
        assertEquals(project, GameDirectory.fromCodeLocation(Files.createDirectories(project.resolve("out/production/desktop"))));
    }

    @Test
    void portableSettingsStayWithBothJarLayouts(@TempDir Path temp) throws IOException {
        Path game = Files.createDirectories(temp.resolve("Roachopia Portable"));
        Path lib = Files.createDirectory(game.resolve("lib"));
        var normal = new SettingsStore(GameDirectory.fromCodeLocation(game.resolve("game.jar")), false);
        var dev = new SettingsStore(GameDirectory.fromCodeLocation(lib.resolve("desktop.jar")), true);
        assertFalse(normal.isReadOnly());
        assertFalse(dev.isReadOnly());
        assertTrue(Files.isRegularFile(game.resolve("config/settings.json")));
        assertTrue(Files.isRegularFile(game.resolve("config/dev/settings.json")));
        assertFalse(Files.exists(game.resolve(".roachopia")));
        assertFalse(Files.exists(lib.resolve("config")));
    }
}
