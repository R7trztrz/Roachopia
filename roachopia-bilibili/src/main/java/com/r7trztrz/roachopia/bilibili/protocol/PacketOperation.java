package com.r7trztrz.roachopia.bilibili.protocol;

/**
 * Known wire operations. Packet retains the actual code for future operations.
 *
 * @author Simon Tian
 */
public enum PacketOperation {
    HEARTBEAT(2),
    HEARTBEAT_REPLY(3),
    MESSAGE(5),
    AUTH(7),
    AUTH_REPLY(8),
    UNKNOWN(-1);

    private final int code;

    PacketOperation(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    static PacketOperation fromCode(int code) {
        return switch (code) {
            case 2 -> HEARTBEAT;
            case 3 -> HEARTBEAT_REPLY;
            case 5 -> MESSAGE;
            case 7 -> AUTH;
            case 8 -> AUTH_REPLY;
            default -> UNKNOWN;
        };
    }
}
