package com.r7trztrz.roachopia.bilibili.protocol;

import java.io.IOException;

/**
 * Signals that the complete message must be discarded before dispatch.
 *
 * @author Simon Tian
 */
public final class PacketDecodeException extends IOException {
    PacketDecodeException(String message) {
        super(message);
    }

    PacketDecodeException(String message, Throwable cause) {
        super(message, cause);
    }
}
