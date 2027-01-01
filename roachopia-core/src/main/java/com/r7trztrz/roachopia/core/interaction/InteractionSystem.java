package com.r7trztrz.roachopia.core.interaction;

import com.r7trztrz.roachopia.core.interaction.event.DanmakuEvent;
import com.r7trztrz.roachopia.core.interaction.event.GiftEvent;
import com.r7trztrz.roachopia.core.interaction.event.LiveEvent;

import java.util.Objects;
import java.util.Optional;

/**
 * One game-thread accumulator per room session. The caller supplies distinct logical events.
 * Only numeric remainders survive between events, never the previous viewer or chat text.
 *
 * @author Simon Tian
 */
public final class InteractionSystem {
    private InteractionRules rules;
    private long danmaku;
    private long goldSeeds;

    /**
     * A single request can represent a large gift without allocating one object per roach.
     *
     * @author Simon Tian
     */
    public record SpawnRequest(long count, SpawnOrigin origin) {
        public SpawnRequest {
            Objects.requireNonNull(origin, "origin");
            if (count <= 0) {
                throw new IllegalArgumentException("Expected a positive spawn count");
            }
        }
    }

    public InteractionSystem(InteractionRules rules) {
        this.rules = Objects.requireNonNull(rules, "rules");
    }

    /** Changing one threshold starts only its counter over and never triggers a retroactive spawn. */
    public void configure(InteractionRules next) {
        if (rules.danmakuPerRoach() != next.danmakuPerRoach()) {
            danmaku = 0;
        }
        if (rules.goldSeedsPerRoach() != next.goldSeedsPerRoach()) {
            goldSeeds = 0;
        }
        rules = next;
    }

    /** Clear unfinished thresholds only at a logical session boundary, never on a transport retry. */
    public void resetRemainders() {
        danmaku = 0;
        goldSeeds = 0;
    }

    public Optional<SpawnRequest> accept(LiveEvent event) {
        Objects.requireNonNull(event, "event");
        long count;
        if (event instanceof DanmakuEvent) {
            if (++danmaku < rules.danmakuPerRoach()) {
                return Optional.empty();
            }
            danmaku = 0;
            count = 1;
        } else if (event instanceof GiftEvent gift) {
            long value = gift.interactionValue();
            long threshold = rules.goldSeedsPerRoach();
            // Subtract the remaining cost before division to avoid overflowing value + goldSeeds.
            long needed = threshold - goldSeeds;
            if (value < needed) {
                goldSeeds += value;
                return Optional.empty();
            }
            long excess = value - needed;
            count = 1 + excess / threshold;
            goldSeeds = excess % threshold;
        } else {
            throw new IllegalArgumentException("Unsupported interaction event");
        }
        return Optional.of(new SpawnRequest(count, SpawnOrigin.from(event)));
    }
}
