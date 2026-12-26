package com.r7trztrz.roachopia.core.interaction.event;

/**
 * A normalized unit of live interaction. Network adapters and the simulator share this contract.
 * Events are transient inputs, not player save data.
 *
 * @author Simon Tian
 */
public sealed interface LiveEvent permits DanmakuEvent, GiftEvent {
    LiveEventMetadata metadata();
}
