package com.r7trztrz.roachopia.bilibili.event;

/**
 * Immutable worker result. Empty also represents unsupported command bodies.
 *
 * @author Simon Tian
 */
public sealed interface CommandPayload permits BilibiliCommand.Chat, GiftBatch, SuperChatPayload,
        GuardPayload, DisplayOrder, BilibiliCommand.RoomStatus, CommandPayload.Empty {
    /**
     * Payload-free command marker.
     *
     * @author Simon Tian
     */
    enum Empty implements CommandPayload { INSTANCE }
}
