package com.r7trztrz.roachopia.bilibili.http;

import com.r7trztrz.roachopia.core.live.LiveConnectionException.Reason;

import java.io.IOException;
import java.util.OptionalInt;

/**
 * Sanitized failure for a single API call. Keep HTTP status and platform codes
 * distinct; neither raw requests nor provider exception chains are retained.
 *
 * @author Simon Tian
 */
public final class BilibiliApiException extends IOException {
    private final Reason reason;
    private final OptionalInt httpStatus;
    private final OptionalInt platformCode;

    private BilibiliApiException(Reason reason, OptionalInt httpStatus, OptionalInt platformCode) {
        super(reason.name());
        this.reason = reason;
        this.httpStatus = httpStatus;
        this.platformCode = platformCode;
    }

    /** Apply the same retry classification to API responses and failed WebSocket upgrades. */
    public static Reason classifyStatus(int status) {
        return switch (status) {
            case 401, 403 -> Reason.ACCESS_DENIED;
            case 408, 504 -> Reason.TIMEOUT;
            case 429 -> Reason.RATE_LIMITED;
            default -> status >= 500 && status < 600 ? Reason.NETWORK : Reason.PROTOCOL;
        };
    }

    static BilibiliApiException transport(Reason reason) {
        return new BilibiliApiException(reason, OptionalInt.empty(), OptionalInt.empty());
    }

    static BilibiliApiException response(int status, Reason reason) {
        return new BilibiliApiException(reason, OptionalInt.of(status), OptionalInt.empty());
    }

    /** Endpoint-specific code mappings belong to the caller. Unknown refusals are not retried. */
    static BilibiliApiException platform(int code) {
        return new BilibiliApiException(Reason.ACCESS_DENIED, OptionalInt.of(200), OptionalInt.of(code));
    }

    /** A valid HTTP envelope contained an unusable endpoint payload. */
    public static BilibiliApiException invalidResponse() {
        return response(200, Reason.PROTOCOL);
    }

    /** Preserve diagnostic codes when an endpoint recognizes a more specific failure. */
    public BilibiliApiException withReason(Reason specific) {
        return new BilibiliApiException(specific, httpStatus, platformCode);
    }

    public Reason reason() {
        return reason;
    }

    public OptionalInt httpStatus() {
        return httpStatus;
    }

    public OptionalInt platformCode() {
        return platformCode;
    }
}
