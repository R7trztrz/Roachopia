package com.r7trztrz.roachopia.bilibili.auth.qr;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.live.auth.LoginException;

/**
 * The outer API envelope is validated by the transport. Only the inner code describes the scan.
 *
 * @author Simon Tian
 */
public final class QrPollDecoder {
    private QrPollDecoder() {}

    public static QrPollStatus decode(JsonNode root) {
        var code = root.path("data").path("code");
        if (!code.isIntegralNumber() || !code.canConvertToInt()) {
            throw new LoginException(LoginException.Reason.PROTOCOL);
        }
        return switch (code.intValue()) {
            case 86101 -> QrPollStatus.WAITING;
            case 86090 -> QrPollStatus.SCANNED;
            case 86038 -> QrPollStatus.EXPIRED;
            case 0 -> QrPollStatus.CONFIRMED;
            default -> QrPollStatus.UNKNOWN;
        };
    }
}
