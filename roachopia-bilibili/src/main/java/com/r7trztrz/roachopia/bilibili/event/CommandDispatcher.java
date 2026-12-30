package com.r7trztrz.roachopia.bilibili.event;

import com.r7trztrz.roachopia.core.live.LiveDiagnostics.Commands;

import java.util.HashMap;
import java.util.Map;

/**
 * Session-scoped routing and bounded counters. Only the serial dispatcher
 * mutates this object after verifying that the attempt is still joined.
 *
 * @author Simon Tian
 */
public final class CommandDispatcher {
    private static final int MAX_UNKNOWN_NAMES = 64;
    private final Map<String, Long> known = new HashMap<>();
    private final Map<String, Long> unknown = new HashMap<>();
    private long unknownCount;
    private long malformed;

    public void accept(BilibiliCommand command) {
        switch (command.type()) {
            case MALFORMED -> malformed++;
            case UNKNOWN -> {
                unknownCount++;
                String name = command.name();
                if (!name.isEmpty() && (unknown.size() < MAX_UNKNOWN_NAMES || unknown.containsKey(name))) {
                    unknown.merge(name, 1L, Long::sum);
                }
            }
            default -> known.merge(command.name(), 1L, Long::sum);
        }
    }

    public Commands snapshot() {
        return new Commands(known, unknown, unknownCount, malformed);
    }
}
