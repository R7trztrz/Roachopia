package com.r7trztrz.roachopia.desktop.asset;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks bundled resources and partial packs without opening a window.
 *
 * @author Simon Tian
 */
class RoachAssetsTest {
    private static final String ROOT = "/assets/roaches/";
    private static final String COVER = "wings/cover-near.png";

    @Test
    void loadsCommonRigAndAllDistinctImages() throws IOException {
        var assets = new RoachAssets();
        var rig = assets.rig();
        assertEquals(new RoachRig.Point(256, 256), rig.origin());
        assertEquals(6, rig.legs().segments().size());
        assertEquals(2, rig.head().antennae().curves().size());
        var common = assets.textures(RoachAssets.COMMON);
        assertEquals(15, common.size());
        assertTrue(common.values().stream().allMatch(image -> image.getPixelReader() != null));
        assertThrows(UnsupportedOperationException.class, common::clear);
    }

    @Test
    void readsEachResourceOnceAndSharesUnchangedImages() throws IOException {
        Map<String, Integer> reads = new HashMap<>();
        var assets = new RoachAssets(path -> {
            reads.merge(path, 1, Integer::sum);
            // Use the far wing as a visibly different stand-in for a replacement.
            if (path.equals(ROOT + "red-wings/" + COVER)) {
                return resource(ROOT + "common/wings/cover-far.png");
            }
            return resource(path);
        });
        var common = assets.textures(RoachAssets.COMMON);
        var red = assets.textures("roachopia:red-wings");
        assertSame(red, assets.textures("roachopia:red-wings"));
        assertNotSame(common.get(COVER), red.get(COVER));
        assertEquals(common.get("wings/cover-far.png").getPixelReader().getArgb(110, 90),
                red.get(COVER).getPixelReader().getArgb(110, 90));
        assertSame(common.get("body/base.png"), red.get("body/base.png"));
        assertTrue(reads.values().stream().allMatch(count -> count == 1));
        assertThrows(IllegalArgumentException.class, () -> assets.textures("roachopia:../bad"));
    }

    @Test
    void missingCommonTextureIsFatal() {
        var error = assertThrows(IOException.class, () -> new RoachAssets(
                path -> path.endsWith(COVER) ? null : resource(path)));
        assertTrue(error.getMessage().contains(COVER));
    }

    @Test
    void corruptOverrideIsReportedInsteadOfFallingBack() throws IOException {
        String broken = ROOT + "broken/" + COVER;
        var assets = new RoachAssets(path -> path.equals(broken)
                ? new ByteArrayInputStream(new byte[]{1, 2}) : resource(path));
        var error = assertThrows(IOException.class, () -> assets.textures("roachopia:broken"));
        assertTrue(error.getMessage().contains(broken));
    }

    @ParameterizedTest
    @ValueSource(strings = {"schemaVersion", "origin", "head", "legs"})
    void rejectsMissingRigFields(String field) throws IOException {
        try (var stream = resource(ROOT + "common/rig.json")) {
            String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            ObjectNode tree = new ObjectMapper().readValue(json, ObjectNode.class);
            tree.remove(field);
            var error = assertThrows(IOException.class, () -> new RoachAssets(
                    path -> new ByteArrayInputStream(tree.toString().getBytes(StandardCharsets.UTF_8))));
            assertTrue(error.getMessage().contains("rig.json"));
        }
    }

    @Test
    void loadsBundledAnimationProfile() throws IOException {
        var profile = new RoachAssets().animation();
        assertEquals(2.6, profile.idle().period());
        assertEquals(56, profile.walk().cycleDistance());
        assertEquals(22.0 / 60, profile.run().cycleDistance() / 200, 1e-9);
        assertEquals(38, profile.run().antennaSweep());
        assertEquals(0.12, profile.transitionDuration());
    }

    @Test
    void missingAnimationReportsTheResourcePath() {
        var error = assertThrows(IOException.class, () -> new RoachAssets(
                path -> path.endsWith("animation.json") ? null : resource(path)));
        assertTrue(error.getMessage().contains("common/animation.json"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"schemaVersion", "idle", "walk", "run", "antennaSweep", "period", "breathing", "cycleDistance",
            "lift", "transitionDuration"})
    void rejectsInvalidAnimationSettings(String field) throws IOException {
        String path = ROOT + "common/animation.json";
        try (var stream = resource(path)) {
            ObjectNode tree = new ObjectMapper().readValue(stream, ObjectNode.class);
            switch (field) {
                case "schemaVersion" -> tree.put(field, 2);
                case "period" -> ((ObjectNode) tree.get("idle")).put(field, 0);
                case "breathing" -> ((ObjectNode) tree.get("idle")).put(field, 1);
                case "cycleDistance" -> ((ObjectNode) tree.get("walk")).put(field, 0);
                case "antennaSweep" -> ((ObjectNode) tree.get("run")).put(field, -1);
                case "lift" -> ((ObjectNode) tree.get("walk")).put(field, -1);
                case "transitionDuration" -> tree.put(field, -1);
                default -> tree.remove(field);
            }
            var error = assertThrows(IOException.class, () -> new RoachAssets(name -> name.equals(path)
                    ? new ByteArrayInputStream(tree.toString().getBytes(StandardCharsets.UTF_8)) : resource(name)));
            assertTrue(error.getMessage().contains(path));
        }
    }

    private static InputStream resource(String path) {
        return RoachAssetsTest.class.getResourceAsStream(path);
    }
}
