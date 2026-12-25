package com.r7trztrz.roachopia.desktop.asset;

import com.r7trztrz.roachopia.core.tool.ToolId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the actual packaged textures and rejects unusable manifests without a stage.
 *
 * @author Simon Tian
 */
class ToolAssetsTest {
    private static final String MANIFEST = "/assets/tools/visuals.json";

    @Test
    void jarRimFollowsTheNarrowerBodyBetweenTheCaps() throws IOException {
        var icon = new ToolAssets().icon(ToolVisuals.Icon.CANISTER);
        var pixels = icon.getPixelReader();
        int unit = (int) icon.getWidth() / 64;
        for (int x : new int[]{10, 53}) {
            assertEquals(0, pixels.getArgb(x * unit, 32 * unit) >>> 24);
            assertNotEquals(0, pixels.getArgb(x * unit, 11 * unit) >>> 24);
        }
    }

    @Test
    void loadsTheWholeSetAndSharesEachImage() throws IOException {
        var assets = new ToolAssets();
        var images = new HashSet<>();
        var layered = Set.of(ToolId.TWEEZERS, ToolId.TONGS, ToolId.SCOOP, ToolId.ELECTRIC_SCRUBBER);
        for (ToolId id : ToolId.values()) {
            assertTrue(images.add(assets.image(id)));
            assertSame(assets.image(id), assets.image(id));
            assertEquals(layered.contains(id), assets.foreground(id).isPresent());
        }
        for (var icon : ToolVisuals.Icon.values()) {
            assertNotNull(assets.icon(icon));
            assertTrue(images.add(assets.icon(icon)));
        }
        assertEquals(new ToolVisuals.Point(.14, .87), assets.visual(ToolId.TWEEZERS).hotspot());
        assertEquals(new ToolVisuals.Point(105, 42), assets.visual(ToolId.CHAIN_STUN_GUN).pointerOffset());
    }

    @ParameterizedTest
    @ValueSource(strings = {"combat/slipper.png", "collection/scoop-front.png", "ui/grip.png"})
    void identifiesMissingTextures(String file) {
        var error = assertThrows(IOException.class, () -> new ToolAssets(path ->
                path.endsWith(file) ? null : getClass().getResourceAsStream(path)));
        assertTrue(error.getMessage().contains(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.87|1.2", "combat/slipper.png|../slipper.png",
            "\"wheelRadius\": 0.34375|\"wheelRadius\": 0.5",
            "\"trayUnits\": 140|\"trayUnits\": 0", "\"jawOverlap\": 0.03|\"jawOverlap\": -1",
            "collection/tongs-front.png|collection/scoop-front.png", "ui/fold.png|../fold.png",
            "\"width\": 112|\"width\": 0", "\"schemaVersion\": 1|\"schemaVersion\": 2"})
    void rejectsInvalidVisuals(String mutation) throws IOException {
        try (var input = getClass().getResourceAsStream(MANIFEST)) {
            assertNotNull(input);
            String json = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            int split = mutation.indexOf('|');
            String invalid = json.replace(mutation.substring(0, split), mutation.substring(split + 1));
            assertNotEquals(json, invalid);
            var error = assertThrows(IOException.class, () -> new ToolAssets(path -> path.equals(MANIFEST)
                    ? new ByteArrayInputStream(invalid.getBytes(StandardCharsets.UTF_8))
                    : getClass().getResourceAsStream(path)));
            assertTrue(error.getMessage().contains(MANIFEST));
        }
    }
}
