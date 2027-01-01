package com.r7trztrz.roachopia.core.live.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable per-session counters. Initial login counts as one success, not a manual or
 * automatic check. Joined requests share the outcome of one validation round.
 *
 * @author Simon Tian
 */
public record SessionDiagnostics(
        UUID loginId, SessionHealth health, Instant establishedAt, Duration uptime,
        Instant lastSuccess, Optional<Instant> nextCheck, Duration lastDuration,
        long manualRequests, long automaticRequests, long mergedRequests,
        long successes, long failures, long consecutiveFailures, long expirations,
        Optional<SessionValidationResult> lastFailure, long retries, Duration interval) {}
