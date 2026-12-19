package com.r7trztrz.roachopia.desktop.config;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.core.world.GameWorldConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the bundled behavior contract without starting JavaFX.
 *
 * @author Simon Tian
 */
class BehaviorProfileLoaderTest {
    @Test
    void loadsCommonSettingsAndRetainsThemWhenCapacityChanges() throws IOException {
        var profile = BehaviorProfileLoader.loadCommon();
        assertEquals(new BehaviorProfile.DurationRange(0.8, 3), profile.idle());
        assertEquals(new BehaviorProfile.DurationRange(1.5, 4.5), profile.walk());
        assertEquals(new BehaviorProfile.DurationRange(0.6, 1.5), profile.run());
        assertEquals(0.15, profile.brakeDuration());
        assertTrue(profile.flight().enabled());
        assertEquals(260, profile.flight().speed());
        assertEquals(30, profile.flight().cooldown());
        assertEquals(0.65, profile.perception().startleProbability());
        assertEquals(0.05, profile.perception().escapeFlightProbability());
        assertEquals(new BehaviorProfile.Decisions(30, 40, 22, 7, 1), profile.walkDecisions());
        assertEquals(new BehaviorProfile.Decisions(55, 39, 0, 5, 1), profile.idleDecisions());
        assertArrayEquals(new int[]{65, 25, 10},
                profile.turns().stream().mapToInt(BehaviorProfile.TurnBand::weight).toArray());
        var config = new GameWorldConfig(100, 64, Optional.of(profile));
        var world = new GameWorld(800, 600, config, new Random(42));
        world.setMaxRoaches(25);
        assertSame(profile, world.config().behavior().orElseThrow());
    }

    @Test
    void reportsMissingResourcePath() {
        var error = assertThrows(IOException.class, () ->
                JsonConfig.read(path -> null, BehaviorProfileLoader.COMMON, BehaviorProfile.class));
        assertTrue(error.getMessage().contains(BehaviorProfileLoader.COMMON));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "2", "1.5", "\"1\"", "1, \"schemaVersion\": 1",
            "1, \"unexpected\": 0"})
    void rejectsMissingInvalidOrDuplicateVersionAndUnknownKeys(String replacement) throws IOException {
        String original;
        try (var stream = getClass().getResourceAsStream(BehaviorProfileLoader.COMMON)) {
            assertNotNull(stream);
            original = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        String key = "\"schemaVersion\": ";
        String json = original.replace(key + "1,", replacement.isEmpty() ? "" : key + replacement + ",");
        assertNotEquals(original, json);
        var error = assertThrows(IOException.class, () -> JsonConfig.read(
                path -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)),
                BehaviorProfileLoader.COMMON, BehaviorProfile.class));
        assertTrue(error.getMessage().contains(BehaviorProfileLoader.COMMON));
        assertNotNull(error.getCause());
    }
}
