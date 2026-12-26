package com.r7trztrz.roachopia.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the production rig and partial packs without rewriting checked-in assets.
 *
 * @author Simon Tian
 */
class AssetGeneratorTest {
    private static final Path ROOT = Path.of("../..");
    private static final Path SOURCES = ROOT.resolve("assets-source/roaches");
    private static final Path RIG = ROOT.resolve(
            "roachopia-desktop/src/main/resources/assets/roaches/common/rig.json");

    @TempDir
    Path temp;

    @Test
    void exportsCommonTexturesAndOnePartialOverride() throws Exception {
        Path sources = temp.resolve("sources");
        try (var paths = Files.walk(SOURCES.resolve("common"))) {
            for (Path file : paths.filter(Files::isRegularFile).toList()) {
                Path copy = sources.resolve(SOURCES.relativize(file));
                Files.createDirectories(copy.getParent());
                Files.copy(file, copy);
            }
        }
        Path wing = Path.of("wings/cover-near.svg");
        Path red = sources.resolve("red-wings").resolve(wing);
        Files.createDirectories(red.getParent());
        Files.writeString(red, Files.readString(sources.resolve("common").resolve(wing))
                .replace("#c69770", "#ff0000"));

        Path output = temp.resolve("out");
        Files.createDirectories(output.resolve("common"));
        Files.copy(RIG, output.resolve("common/rig.json"));
        assertEquals(17, AssetGenerator.generate(sources, output));
        assertFalse(Files.exists(output.resolve("red-wings/body")));
        assertFalse(Files.exists(output.resolve("common/paths")));

        try (var files = Files.walk(output)) {
            for (Path png : files.filter(file -> file.toString().endsWith(".png")).toList()) {
                var image = ImageIO.read(png.toFile());
                assertEquals(256, image.getWidth());
                assertEquals(256, image.getHeight());
                assertEquals(0, image.getRGB(0, 0) >>> 24);
                int[] pixels = image.getRGB(0, 0, 256, 256, null, 0, 256);
                assertTrue(java.util.Arrays.stream(pixels).anyMatch(p -> (p >>> 24) != 0), png.toString());
            }
        }
        Path folder = output.resolve("red-wings/wings");
        var normal = ImageIO.read(folder.resolve("cover-near.png").toFile());
        var outline = ImageIO.read(folder.resolve("cover-near-outline.png").toFile());
        assertEquals(0xffff0000, normal.getRGB(160, 110));
        assertEquals(0xfffff7e6, outline.getRGB(160, 110));
        assertTrue(opaquePixels(outline) > opaquePixels(normal));
    }

    @Test
    void exportsTransparentToolsAndRegisteredForegrounds() throws Exception {
        var runtime = ROOT.resolve("roachopia-desktop/src/main/resources/assets/tools");
        Files.copy(runtime.resolve("visuals.json"), temp.resolve("visuals.json"));
        assertEquals(25, AssetGenerator.generateTools(ROOT.resolve("assets-source/tools"), temp));
        try (var files = Files.walk(temp)) {
            for (Path png : files.filter(file -> file.toString().endsWith(".png")).toList()) {
                var image = ImageIO.read(png.toFile());
                assertEquals(256, image.getWidth());
                assertEquals(256, image.getHeight());
                assertEquals(0, image.getRGB(0, 0) >>> 24, png.toString());
                assertTrue(opaquePixels(image) > 0, png.toString());
                String name = png.getFileName().toString();
                if (name.endsWith("-front.png")) {
                    var base = ImageIO.read(png.resolveSibling(name.replace("-front", "")).toFile());
                    assertTrue(opaquePixels(image) < opaquePixels(base), name);
                    for (int y = 0; y < 256; y++) {
                        for (int x = 0; x < 256; x++) {
                            if ((image.getRGB(x, y) >>> 24) == 255) {
                                assertEquals(base.getRGB(x, y), image.getRGB(x, y), name);
                            }
                        }
                    }
                }
            }
        }
    }

    private long opaquePixels(java.awt.image.BufferedImage image) {
        return java.util.Arrays.stream(image.getRGB(0, 0, 256, 256, null, 0, 256))
                .filter(pixel -> (pixel >>> 24) == 255).count();
    }

    @Test
    void exportsShopArtworkWithTransparentMargins() throws Exception {
        assertEquals(2, AssetGenerator.generateShop(ROOT.resolve("assets-source/shop"), temp));
        for (String name : new String[]{"rochi.png", "lock.png"}) {
            var image = ImageIO.read(temp.resolve(name).toFile());
            assertEquals(256, image.getWidth());
            assertEquals(256, image.getHeight());
            assertEquals(255, image.getRGB(128, 128) >>> 24);
            for (int i = 0; i < 256; i++) {
                assertEquals(0, image.getRGB(0, i) >>> 24);
                assertEquals(0, image.getRGB(255, i) >>> 24);
                assertEquals(0, image.getRGB(i, 0) >>> 24);
                assertEquals(0, image.getRGB(i, 255) >>> 24);
            }
        }
    }

    @Test
    void missingCommonSourceFailsBeforeWritingAnyTextures() throws IOException {
        Files.createDirectories(temp.resolve("common"));
        Files.copy(RIG, temp.resolve("common/rig.json"));
        assertThrows(IOException.class, () -> AssetGenerator.generate(temp, temp));
        assertFalse(Files.exists(temp.resolve("common/body")));
    }
}
