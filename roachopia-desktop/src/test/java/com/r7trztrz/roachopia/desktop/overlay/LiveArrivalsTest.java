package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.interaction.InteractionRules;
import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;
import com.r7trztrz.roachopia.core.interaction.SpawnPolicy;
import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEventMetadata;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;
import com.r7trztrz.roachopia.core.interaction.event.LiveUser;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies session boundaries and trigger attribution without a live connection.
 *
 * @author Simon Tian
 */
class LiveArrivalsTest {
    @Test
    void pacingChangesPreserveThresholdProgressAndPendingOrigins() {
        var settings = DesktopSettings.defaults().withInteraction(new InteractionRules(2, 1));
        var session = new LiveArrivals(settings, false);
        var world = new GameWorld(800, 600);
        session.accept(chat("first"));
        session.configure(settings.withSpawn(new SpawnPolicy(20, 1, false, 100)));
        var trigger = chat("second");
        session.accept(trigger);
        assertEquals(1, session.pendingProperty().get());
        assertEquals(0, new LiveArrivals(settings, false).pendingProperty().get());
        session.advance(world, .5);
        assertEquals(0, world.roaches().size());
        session.configure(settings.withSpawn(new SpawnPolicy(20, 1, true, 100)));
        session.advance(world, 0);
        assertEquals(SpawnOrigin.from(trigger), world.roaches().get(0).origin());
        assertEquals(0, session.pendingProperty().get());
    }

    private static DanmakuEvent chat(String id) {
        var metadata = new LiveEventMetadata(LivePlatform.SIMULATOR, "room", Optional.empty(),
                LiveUser.identified(id, null), Instant.EPOCH, Instant.EPOCH);
        return new DanmakuEvent(metadata, "hello");
    }
}
