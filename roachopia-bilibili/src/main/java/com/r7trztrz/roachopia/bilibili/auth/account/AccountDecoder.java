package com.r7trztrz.roachopia.bilibili.auth.account;

import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.live.auth.LoginException;
import com.r7trztrz.roachopia.core.live.auth.LoginIdentity;

import java.util.Optional;

/**
 * Verify the authoritative account response before exposing optional display fields.
 *
 * @author Simon Tian
 */
public final class AccountDecoder {
    private AccountDecoder() {}

    public static LoginIdentity decode(JsonNode root) {
        var data = root.path("data");
        var loggedIn = data.path("isLogin");
        if (loggedIn.isBoolean() && !loggedIn.booleanValue()) {
            throw new LoginException(LoginException.Reason.ACCESS_DENIED);
        }
        var uid = data.path("mid");
        if (!loggedIn.isBoolean() || !uid.isIntegralNumber() || !uid.canConvertToLong() || uid.longValue() <= 0) {
            throw new LoginException(LoginException.Reason.PROTOCOL);
        }
        return new LoginIdentity(Long.toString(uid.longValue()), Optional.ofNullable(data.path("uname").textValue()),
                AvatarLoader.source(data.path("face").textValue()), Optional.empty());
    }
}
