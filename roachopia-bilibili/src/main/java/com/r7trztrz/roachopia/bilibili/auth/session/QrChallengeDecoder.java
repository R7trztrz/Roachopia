package com.r7trztrz.roachopia.bilibili.auth.session;

import com.r7trztrz.roachopia.bilibili.auth.qr.QrCodeEncoder;
import com.fasterxml.jackson.databind.JsonNode;
import com.r7trztrz.roachopia.core.live.auth.LoginException;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Bind the displayed QR to the exact polling key. Encode the original validated URL,
 * never a reconstructed query or a URL from a redirect.
 *
 * @author Simon Tian
 */
final class QrChallengeDecoder {
    private static final int MAX_URL_LENGTH = 2048;
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{16,256}");
    private static final Pattern PARAMETER = Pattern.compile("[A-Za-z0-9_-]+");

    private QrChallengeDecoder() {}

    static QrChallenge decode(JsonNode response, UUID loginId, long issuedAt) {
        var data = response.path("data");
        String url = data.path("url").textValue();
        String key = data.path("qrcode_key").textValue();
        if (url == null || url.length() > MAX_URL_LENGTH || key == null || !KEY.matcher(key).matches()) {
            throw invalid();
        }
        try {
            URI uri = new URI(url);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !isScanTarget(uri)
                    || uri.getRawFragment() != null || uri.getRawQuery() == null) {
                throw invalid();
            }
            boolean found = false;
            for (String item : uri.getRawQuery().split("&", -1)) {
                int separator = item.indexOf('=');
                if (separator <= 0 || !PARAMETER.matcher(item.substring(0, separator)).matches()) throw invalid();
                if ("qrcode_key".equals(item.substring(0, separator))) {
                    if (found || !key.equals(item.substring(separator + 1))) throw invalid();
                    found = true;
                }
            }
            if (!found) throw invalid();
        } catch (URISyntaxException malformed) {
            // The checked exception includes its raw input.
            throw invalid();
        }
        return new QrChallenge(loginId, issuedAt, key, QrCodeEncoder.encode(url));
    }

    /** Keep each observed host bound to its own scan route, including the earlier web flow. */
    private static boolean isScanTarget(URI uri) {
        String authority = uri.getRawAuthority();
        String path = uri.getRawPath();
        return ("account.bilibili.com".equalsIgnoreCase(authority) && "/h5/account-h5/auth/scan-web".equals(path))
                || ("passport.bilibili.com".equalsIgnoreCase(authority) && "/h5-app/passport/login/scan".equals(path));
    }

    private static LoginException invalid() {
        return new LoginException(LoginException.Reason.PROTOCOL);
    }
}
