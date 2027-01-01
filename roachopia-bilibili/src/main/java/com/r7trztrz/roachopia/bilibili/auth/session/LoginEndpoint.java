package com.r7trztrz.roachopia.bilibili.auth.session;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;

/**
 * Fixed HTTPS targets for the login workflow. Account and channel requests have distinct cookie policies.
 *
 * @author Simon Tian
 */
enum LoginEndpoint {
    DEVICE("https://api.bilibili.com/x/frontend/finger/spi"),
    GENERATE("https://passport.bilibili.com/x/passport-login/web/qrcode/generate?source=main-fe-header"),
    POLL("https://passport.bilibili.com/x/passport-login/web/qrcode/poll?source=main-fe-header"),
    ACCOUNT("https://api.bilibili.com/x/web-interface/nav"),
    CHANNEL("https://api.live.bilibili.com/xlive/web-room/v1/index/getDanmuInfo");

    final URI uri;

    LoginEndpoint(String target) {
        uri = URI.create(target);
    }

    HttpRequest.Builder request(String key) {
        // A channel request must be prepared for the canonical room before authorization.
        if (this == CHANNEL) throw LoginCookieParser.invalid();
        URI destination = uri;
        if (this == POLL) {
            if (key == null || key.isBlank() || key.length() > 1024) throw LoginCookieParser.invalid();
            destination = URI.create(uri + "&qrcode_key=" + URLEncoder.encode(key, StandardCharsets.UTF_8));
        } else if (key != null) {
            throw LoginCookieParser.invalid();
        }
        return HttpRequest.newBuilder(destination).GET()
                .header("Accept", "application/json")
                .header("Referer", "https://www.bilibili.com/")
                .header("Origin", "https://www.bilibili.com");
    }

    private static boolean deviceCookie(String name) {
        return name.equals("buvid3") || name.equals("buvid4") || name.equals("b_nut");
    }

    boolean accepts(String name) {
        if (this == CHANNEL) return sends(name);
        return switch (name) {
            case "SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "sid" ->
                    this == POLL || this == ACCOUNT;
            default -> deviceCookie(name);
        };
    }

    boolean sends(String name) {
        return switch (this) {
            case ACCOUNT -> accepts(name);
            case CHANNEL -> name.equals("SESSDATA") || name.equals("DedeUserID") || deviceCookie(name);
            case GENERATE, POLL -> deviceCookie(name);
            case DEVICE -> false;
        };
    }
}
