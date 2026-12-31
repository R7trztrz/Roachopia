package com.r7trztrz.roachopia.core.live.auth;

import java.net.URI;
import java.util.Objects;
import java.util.Optional;

/**
 * Verified account display data. The optional room is a suggestion, never proof of ownership.
 * Adapters validate platform-specific identifiers and avatar hosts before publication.
 *
 * @author Simon Tian
 */
public record LoginIdentity(String userId, String nickname, Optional<URI> avatar, Optional<String> roomId) {
    public LoginIdentity {
        userId = identifier(userId);
        nickname = Objects.requireNonNull(nickname, "nickname").strip();
        if (nickname.isEmpty() || nickname.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid nickname");
        }
        roomId = Objects.requireNonNull(roomId, "roomId").map(LoginIdentity::identifier);
        Objects.requireNonNull(avatar, "avatar").ifPresent(uri -> {
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawFragment() != null || uri.getRawQuery() != null) {
                throw new IllegalArgumentException("Invalid public avatar URI");
            }
        });
    }

    private static String identifier(String value) {
        String id = Objects.requireNonNull(value, "identifier").strip();
        if (id.isEmpty() || id.equals("0") || id.codePoints().anyMatch(c ->
                Character.isWhitespace(c) || Character.isISOControl(c))) {
            throw new IllegalArgumentException("Invalid account or room identifier");
        }
        return id;
    }

    @Override
    public String toString() {
        return "LoginIdentity[redacted]";
    }
}
