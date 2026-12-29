package com.r7trztrz.roachopia.bilibili.protocol;

/**
 * The wire version selects the representation of the body.
 *
 * @author Simon Tian
 */
public enum PacketVersion {
    NORMAL(0), CONTROL(1), ZLIB(2), BROTLI(3);

    private final int code;

    PacketVersion(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    static PacketVersion fromCode(int code) throws PacketDecodeException {
        return switch (code) {
            case 0 -> NORMAL;
            case 1 -> CONTROL;
            case 2 -> ZLIB;
            case 3 -> BROTLI;
            default -> throw new PacketDecodeException("Unsupported packet version: " + code);
        };
    }
}
