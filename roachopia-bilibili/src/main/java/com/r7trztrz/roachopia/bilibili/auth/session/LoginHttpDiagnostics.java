package com.r7trztrz.roachopia.bilibili.auth.session;

/**
 * Completed login exchanges only. Each request has exactly one outcome.
 * This snapshot deliberately carries no endpoint, identity, payload or credentials.
 *
 * @author Simon Tian
 */
public record LoginHttpDiagnostics(long requests, long successfulRequests, long timeouts, long networkFailures,
                                   long protocolFailures, long rateLimited, long accessDenied,
                                   long cancelledRequests) {}
