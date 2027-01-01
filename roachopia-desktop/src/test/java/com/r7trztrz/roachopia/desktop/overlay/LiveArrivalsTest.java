package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.interaction.InteractionRules;
import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;
import com.r7trztrz.roachopia.core.interaction.SpawnPolicy;
import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftPaymentType;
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

    @Test
    void manualSwitchClearsBothRemaindersButPreservesScheduledOriginsAndElapsedTime() {
        var settings = DesktopSettings.defaults().withInteraction(new InteractionRules(2, 100))
                .withSpawn(new SpawnPolicy(20, 1, false, 100));
        var arrivals = new LiveArrivals(settings, false);
        var world = new GameWorld(800, 600);
        var original = chat("old");
        arrivals.accept(original);
        arrivals.accept(original);
        arrivals.accept(original);
        arrivals.accept(new GiftEvent(original.metadata(), "1", "ticket", 1, 99, GiftPaymentType.PAID));
        arrivals.advance(world, .5);
        arrivals.resetRemainders();
        var next = chat("new");
        arrivals.accept(next);
        arrivals.accept(new GiftEvent(next.metadata(), "1", "ticket", 1, 1, GiftPaymentType.PAID));
        assertEquals(1, arrivals.pendingProperty().get());
        arrivals.advance(world, .5);
        assertEquals(SpawnOrigin.from(original), world.roaches().get(0).origin());
        assertEquals(0, arrivals.pendingProperty().get());
        arrivals.accept(next);
        arrivals.accept(new GiftEvent(next.metadata(), "1", "ticket", 1, 99, GiftPaymentType.PAID));
        assertEquals(2, arrivals.pendingProperty().get());
    }

    private static DanmakuEvent chat(String id) {
        var metadata = new LiveEventMetadata(LivePlatform.SIMULATOR, "room", Optional.empty(),
                LiveUser.identified(id, null), Instant.EPOCH, Instant.EPOCH);
        return new DanmakuEvent(metadata, "hello");
    }
}
