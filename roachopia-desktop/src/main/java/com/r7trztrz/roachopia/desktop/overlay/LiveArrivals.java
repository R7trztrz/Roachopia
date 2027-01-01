package com.r7trztrz.roachopia.desktop.overlay;

import com.r7trztrz.roachopia.core.interaction.InteractionSystem;
import com.r7trztrz.roachopia.core.interaction.InteractionSystem.SpawnRequest;
import com.r7trztrz.roachopia.core.interaction.SpawnOrigin;
import com.r7trztrz.roachopia.core.interaction.SpawnPolicy;
import com.r7trztrz.roachopia.core.interaction.SpawnScheduler;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.world.GameWorld;
import com.r7trztrz.roachopia.desktop.settings.DesktopSettings;
import javafx.beans.property.ReadOnlyLongProperty;
import javafx.beans.property.ReadOnlyLongWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;

/**
 * Owns one FX-thread interaction session, including while the overlay is hidden.
 *
 * @author Simon Tian
 */
public final class LiveArrivals {
    private final InteractionSystem rules;
    private final SpawnScheduler scheduler;
    private final ReadOnlyLongWrapper pending = new ReadOnlyLongWrapper();
    private final ReadOnlyObjectWrapper<Diagnostics> diagnostics;
    private SpawnPolicy policy;
    private long discarded;

    LiveArrivals(DesktopSettings settings, boolean developer) {
        policy = settings.spawn();
        rules = new InteractionSystem(settings.interaction());
        scheduler = new SpawnScheduler(policy);
        diagnostics = developer ? new ReadOnlyObjectWrapper<>() : null;
        publish(0);
    }

    public void configure(DesktopSettings settings) {
        rules.configure(settings.interaction());
        policy = settings.spawn();
        publish(scheduler.configure(policy));
    }

    public void accept(LiveEvent event) {
        rules.accept(event).ifPresent(this::submit);
    }

    void enqueueDebug(long count) {
        submit(new SpawnRequest(count, SpawnOrigin.DEVELOPER));
    }

    private void submit(SpawnRequest request) {
        publish(scheduler.submit(request));
    }

    void advance(GameWorld world, double seconds) {
        scheduler.advance(world, seconds);
        if (pending.get() != scheduler.pending()) {
            publish(0);
        }
    }

    /** Start a fresh interaction session without disturbing queued origins or delivery credit. */
    public void resetRemainders() {
        rules.resetRemainders();
    }

    public void clear() {
        scheduler.clear();
        publish(0);
    }

    public ReadOnlyLongProperty pendingProperty() {
        return pending.getReadOnlyProperty();
    }

    /**
     * Developer-only snapshot with no presentation or viewer data.
     *
     * @author Simon Tian
     */
    record Diagnostics(long pending, int batches, long discarded, SpawnPolicy policy) {
    }

    ReadOnlyObjectProperty<Diagnostics> diagnosticsProperty() {
        return diagnostics.getReadOnlyProperty();
    }

    private void publish(long overflow) {
        pending.set(scheduler.pending());
        if (diagnostics != null) {
            discarded += Math.min(Long.MAX_VALUE - discarded, overflow);
            diagnostics.set(new Diagnostics(pending.get(), scheduler.batchCount(), discarded, policy));
        }
    }
}
