package com.r7trztrz.roachopia.core.interaction;

import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;
import com.r7trztrz.roachopia.core.tool.ToolId;
import com.r7trztrz.roachopia.core.world.GameWorld;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks that provenance stays with the individual across movement, death and pickup.
 *
 * @author Simon Tian
 */
class SpawnOriginTest {
    private final GameWorld world = new GameWorld(800, 600);

    private LiveEventMetadata metadata(LivePlatform platform, LiveUser user) {
        return new LiveEventMetadata(platform, "room", Optional.of("message"), user, Instant.EPOCH, Instant.EPOCH);
    }

    @Test
    void localOriginsNeverImplyViewerIdentity() {
        assertEquals(SpawnOrigin.MANUAL, world.spawnRoach().orElseThrow().origin());
        for (var origin : List.of(SpawnOrigin.INITIAL, SpawnOrigin.MANUAL, SpawnOrigin.DEVELOPER,
                SpawnOrigin.BREEDING, SpawnOrigin.UNKNOWN)) {
            assertTrue(origin.platform().isEmpty());
            assertTrue(origin.userId().isEmpty());
            var roach = world.spawnRoach(origin).orElseThrow();
            assertEquals(origin, world.killRoach(roach.id(), ToolId.SLIPPER, true).orElseThrow().corpse().origin());
        }
    }

    @Test
    void aSharedGiftOriginNeverReusesIndividualIdentity() {
        var data = metadata(LivePlatform.BILIBILI, LiveUser.identified("uid:89", "name"));
        var origin = SpawnOrigin.from(new GiftEvent(data, "1", "gift", 2, 10000, GiftPaymentType.PAID));
        assertEquals(SpawnOrigin.Trigger.GIFT, origin.trigger());
        assertEquals(Optional.of(LivePlatform.BILIBILI), origin.platform());
        assertEquals(Optional.of("uid:89"), origin.userId());
        assertFalse(origin.toString().contains("uid:89"));
        var first = world.spawnRoach(origin).orElseThrow();
        var second = world.spawnRoach(origin).orElseThrow();
        assertNotEquals(first.id(), second.id());
        world.resize(640, 480);
        world.update(1);
        var body = world.killRoach(first.id(), ToolId.INSECTICIDE, false).orElseThrow().corpse();
        assertEquals(first.id(), body.id());
        assertEquals(origin, body.origin());
        assertEquals(origin, second.origin());
        world.update(.25);
        world.dropCorpse(world.collectCorpse(first.id()).orElseThrow(), 52, 64);
        assertEquals(body, world.corpses().get(0).at(body.x(), body.y()));
        assertEquals(52, world.corpses().get(0).x());
        assertEquals(64, world.corpses().get(0).y());
    }

    @Test
    void anonymousChatKeepsItsTriggerAndPlatformAtThePopulationLimit() {
        var origin = SpawnOrigin.from(new DanmakuEvent(metadata(LivePlatform.SIMULATOR, LiveUser.anonymous()), "hi"));
        assertEquals(SpawnOrigin.Trigger.DANMAKU, origin.trigger());
        assertEquals(Optional.of(LivePlatform.SIMULATOR), origin.platform());
        assertTrue(origin.userId().isEmpty());
        world.setMaxRoaches(1);
        var roach = world.spawnRoach(origin).orElseThrow();
        assertTrue(world.spawnRoach(SpawnOrigin.MANUAL).isEmpty());
        assertEquals(origin, roach.origin());
    }

    @Test
    void rejectsInconsistentAttribution() {
        var platform = Optional.of(LivePlatform.BILIBILI);
        assertThrows(IllegalArgumentException.class,
                () -> new SpawnOrigin(SpawnOrigin.Trigger.MANUAL, platform, Optional.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> new SpawnOrigin(SpawnOrigin.Trigger.UNKNOWN, Optional.empty(), Optional.of("id")));
        assertThrows(IllegalArgumentException.class,
                () -> new SpawnOrigin(SpawnOrigin.Trigger.GIFT, Optional.empty(), Optional.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> new SpawnOrigin(SpawnOrigin.Trigger.DANMAKU, platform, Optional.of("0")));
        assertThrows(NullPointerException.class, () -> world.spawnRoach(null));
    }
}
