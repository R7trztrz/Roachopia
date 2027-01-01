package com.r7trztrz.roachopia.bilibili.auth.room;

import java.time.Duration;

/**
 * Aggregate counters only. No account, room, link or session identifiers are retained.
 *
 * @author Simon Tian
 */
public record RoomVerificationDiagnostics(long attempts, long owned, long others, long unknown,
                                          long failures, long cancellations, long lateResults,
                                          Duration lastDuration) {}
