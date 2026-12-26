package com.r7trztrz.roachopia.core.interaction;

import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;
import com.r7trztrz.roachopia.core.interaction.event.LivePlatform;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable origin shared by an individual and its corpse. Never retains the original message,
 * viewer name or other session data. The viewer ID belongs to the triggering platform.
 *
 * @author Simon Tian
 */
public record SpawnOrigin(Trigger trigger, Optional<LivePlatform> platform, Optional<String> userId) {
    /**
     * UNKNOWN is reserved for individuals whose origin was not recorded.
     *
     * @author Simon Tian
     */
    public enum Trigger {
        UNKNOWN, INITIAL, MANUAL, DEVELOPER, DANMAKU, GIFT, BREEDING
    }

    public static final SpawnOrigin UNKNOWN = local(Trigger.UNKNOWN);
    public static final SpawnOrigin INITIAL = local(Trigger.INITIAL);
    public static final SpawnOrigin MANUAL = local(Trigger.MANUAL);
    public static final SpawnOrigin DEVELOPER = local(Trigger.DEVELOPER);
    public static final SpawnOrigin BREEDING = local(Trigger.BREEDING);

    public SpawnOrigin {
        Objects.requireNonNull(trigger, "trigger");
        Objects.requireNonNull(platform, "platform");
        Objects.requireNonNull(userId, "userId");
        boolean live = trigger == Trigger.DANMAKU || trigger == Trigger.GIFT;
        if (live != platform.isPresent() || (!live && userId.isPresent())) {
            throw new IllegalArgumentException("Only live triggers require a platform and allow a viewer ID");
        }
        userId.ifPresent(id -> {
            if (id.isBlank() || !id.equals(id.strip()) || id.equals("0")) {
                throw new IllegalArgumentException("Expected a normalized viewer ID or no ID");
            }
        });
    }

    private static SpawnOrigin local(Trigger trigger) {
        return new SpawnOrigin(trigger, Optional.empty(), Optional.empty());
    }

    /** Pass only the event that crossed the threshold, even if its sender is anonymous. */
    public static SpawnOrigin from(LiveEvent event) {
        Objects.requireNonNull(event, "event");
        Trigger trigger;
        if (event instanceof DanmakuEvent) {
            trigger = Trigger.DANMAKU;
        } else if (event instanceof GiftEvent) {
            trigger = Trigger.GIFT;
        } else {
            throw new IllegalArgumentException("Unsupported spawn event");
        }
        var metadata = event.metadata();
        return new SpawnOrigin(trigger, Optional.of(metadata.platform()), metadata.user().id());
    }

    @Override
    public String toString() {
        return "SpawnOrigin[trigger=" + trigger + ", platform=" + platform + ", identified=" + userId.isPresent() + "]";
    }
}
