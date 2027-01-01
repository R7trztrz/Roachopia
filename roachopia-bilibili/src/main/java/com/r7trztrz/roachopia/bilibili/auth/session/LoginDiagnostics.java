package com.r7trztrz.roachopia.bilibili.auth.session;

/**
 * Public aggregate counters and progress only. Times in milliseconds, retry countdown in seconds.
 *
 * @author Simon Tian
 */
public record LoginDiagnostics(long pollRequests, long waitingForScan, long waitingForConfirmation,
        long confirmed, long expired, long stateTransitions, long stateRegressions, long retries,
        long unknownStatuses, long discardedResults, int retryNumber, long retrySeconds,
        long issueMillis, long scanMillis, long confirmationMillis, long verificationMillis,
        boolean lookingUpRoom, boolean loadingAvatar, boolean finishingPoll) {}
