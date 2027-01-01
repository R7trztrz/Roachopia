package com.r7trztrz.roachopia.bilibili.connection;

import com.r7trztrz.roachopia.bilibili.auth.room.RoomOwnership;

import java.time.Duration;
import java.util.Optional;

/**
 * Immutable per-room login counters. The snapshot deliberately excludes all credentials and identifiers.
 *
 * @author Simon Tian
 */
public record LoginConnectionDiagnostics(boolean authenticated, Optional<RoomOwnership> ownership,
                                         long attempts, long joined, long identityChecks, long ownershipDenials,
                                         long sessionStops, long rejectedJoins, long tokenRefreshes,
                                         Duration connectedFor) {}
