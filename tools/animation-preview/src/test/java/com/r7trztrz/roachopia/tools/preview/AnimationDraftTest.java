package com.r7trztrz.roachopia.tools.preview;

import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.desktop.animation.ToolAnimations;
import com.r7trztrz.roachopia.desktop.config.JsonConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Reopen exported files through the same strict reader as the desktop application.
 *
 * @author Simon Tian
 */
class AnimationDraftTest {
    private final ToolAnimations defaults = JsonConfig.read(AnimationDraftTest.class::getResourceAsStream,
            "/assets/tools/animation.json", ToolAnimations.class);

    AnimationDraftTest() throws IOException {
    }

    @Test
    void exportsTheWholeValidatedManifestAndKeepsDefaults(@TempDir Path folder) throws IOException {
        var draft = new AnimationDraft(defaults);
        draft.set("/strikes/SLIPPER/liftHeight", 45);
        draft.set("/spray/particles", 68);
        draft.set("/impact/sparks", 14);
        draft.set("/impactSeconds", .35);
        draft.set("/laser/arcJitter", .105);
        draft.set("/cleaning/recoilSeconds", .21);
        draft.set("/cleaning/brush/scaleY", .76);
        draft.set("/cleaning/arcCount", 10);
        assertThrows(IllegalArgumentException.class, () -> draft.set("/cleaning/mistCount", 0));
        draft.set("/tweezers/closeSeconds", .11);
        draft.set("/tongs/spacingY", -6);
        draft.set("/scoop/tiltDegrees", -15);
        draft.set("/vacuum/ejectHeight", 75);
        var path = folder.resolve("animation.json");
        draft.export(path);
        var bytes = Files.readAllBytes(path);
        var parsed = JsonConfig.read(ignored -> new ByteArrayInputStream(bytes), path.toString(), ToolAnimations.class);
        assertEquals(draft.current(), parsed);
        assertEquals(45, parsed.strikes().get(ToolId.SLIPPER).liftHeight());
        assertEquals(68, parsed.spray().particles());
        assertEquals(14, parsed.impact().sparks());
        assertEquals(.35, parsed.impactSeconds());
        assertEquals(.105, parsed.laser().arcJitter());
        assertEquals(.21, parsed.cleaning().recoilSeconds());
        assertEquals(.11, parsed.tweezers().closeSeconds());
        assertEquals(-6, parsed.tongs().spacingY());
        assertEquals(-15, parsed.scoop().tiltDegrees());
        assertEquals(75, parsed.vacuum().ejectHeight());
        assertEquals(defaults.strikes().get(ToolId.SWATTER), parsed.strikes().get(ToolId.SWATTER));
        draft.reset();
        assertEquals(defaults, draft.current());
        assertArrayEquals(bytes, Files.readAllBytes(path));
    }

    @Test
    void invalidEditsLeaveTheLastValidDraftIntact() {
        var draft = new AnimationDraft(defaults);
        assertThrows(IllegalArgumentException.class, () -> draft.set("/impact/arcs", 1.5));
        assertThrows(IllegalArgumentException.class, () -> draft.set("/laser/arcSeconds", 0));
        assertThrows(IllegalArgumentException.class, () -> draft.set("/missing", 3));
        assertEquals(defaults, draft.current());
        assertEquals(defaults.laser().arcSeconds(), draft.get("/laser/arcSeconds"));
    }
}
