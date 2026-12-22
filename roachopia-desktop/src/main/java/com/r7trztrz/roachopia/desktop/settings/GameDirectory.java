package com.r7trztrz.roachopia.desktop.settings;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Locates portable game data relative to the installation, independent of the
 * working directory used by an IDE, Maven or a desktop shortcut.
 *
 * @author Simon Tian
 */
public final class GameDirectory {
    private GameDirectory() {
    }

    public static Path root() {
        String launcher = System.getProperty("jpackage.app-path");
        if (launcher != null && !launcher.isBlank()) {
            return Path.of(launcher).toAbsolutePath().normalize().getParent();
        }
        try {
            var location = GameDirectory.class.getProtectionDomain().getCodeSource().getLocation();
            return fromCodeLocation(Path.of(location.toURI()));
        } catch (URISyntaxException error) {
            throw new IllegalStateException("Invalid game location", error);
        }
    }

    static Path fromCodeLocation(Path location) {
        Path source = location.toAbsolutePath().normalize();
        Path directory = Files.isDirectory(source) ? source : source.getParent();
        // Maven may load either target/classes or the packaged desktop JAR.
        for (Path candidate = directory; candidate != null; candidate = candidate.getParent()) {
            if (Files.isRegularFile(candidate.resolve("pom.xml"))
                    && Files.isRegularFile(candidate.resolve("roachopia-desktop/pom.xml"))
                    && Files.isRegularFile(candidate.resolve("roachopia-app/pom.xml"))) {
                return candidate;
            }
        }
        // Portable distributions may keep dependency JARs inside lib.
        if (directory.getFileName() != null && directory.getFileName().toString().equals("lib")) {
            return directory.getParent();
        }
        return directory;
    }
}
