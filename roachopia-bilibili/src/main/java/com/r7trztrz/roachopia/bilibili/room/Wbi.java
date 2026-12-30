package com.r7trztrz.roachopia.bilibili.room;

import com.fasterxml.jackson.databind.JsonNode;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Pure Bilibili WBI request signing, separated from HTTP and system time for offline tests.
 *
 * @author Simon Tian
 */
final class Wbi {
    private static final int[] MIXIN_KEY_ENC_TAB = {
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
    };
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final char[] HEX_UPPER = "0123456789ABCDEF".toCharArray();
    private static final Pattern FILTERED = Pattern.compile("[!'()*]");

    private Wbi() {
    }

    /**
     * Navigation material scoped to one initialization attempt.
     *
     * @author Simon Tian
     */
    record Keys(String imgKey, String subKey) {
        @Override
        public String toString() {
            return "Keys[redacted]";
        }

        Keys {
            if (!isKey(imgKey) || !isKey(subKey)) {
                throw new IllegalArgumentException("Invalid WBI key format");
            }
        }

        private static boolean isKey(String key) {
            return key != null && key.matches("[0-9a-fA-F]{32}");
        }
    }

    /** The nav endpoint still returns usable wbi_img values when its account code is -101. */
    static Keys parseNav(JsonNode navigation) {
        if (navigation == null) throw new IllegalStateException("Missing WBI navigation data");
        var images = navigation.path("data").path("wbi_img");
        try {
            return new Keys(keyFromUrl(images.path("img_url").textValue()),
                    keyFromUrl(images.path("sub_url").textValue()));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("Invalid WBI navigation data", invalid);
        }
    }

    private static String keyFromUrl(String url) {
        if (url == null || url.isBlank()) throw new IllegalArgumentException();
        String path = URI.create(url).getPath();
        if (path == null) throw new IllegalArgumentException();
        String name = path.substring(path.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    static String mixinKey(String imgKey, String subKey) {
        Objects.requireNonNull(imgKey, "imgKey");
        Objects.requireNonNull(subKey, "subKey");
        String raw = imgKey + subKey;
        if (raw.length() < 64) throw new IllegalArgumentException("Insufficient WBI key length");
        StringBuilder mixin = new StringBuilder(32);
        for (int index : MIXIN_KEY_ENC_TAB) {
            if (mixin.length() == 32) break;
            mixin.append(raw.charAt(index));
        }
        return mixin.toString();
    }

    /**
     * Adds wts, sorts and filters the request parameters, then appends w_rid to the returned query map.
     */
    static Map<String, String> sign(Map<String, String> parameters, Keys keys, long unixSeconds) {
        Objects.requireNonNull(parameters, "parameters");
        Objects.requireNonNull(keys, "keys");
        var sorted = new TreeMap<String, String>();
        parameters.forEach((name, value) -> {
            if (name == null || name.isEmpty()) throw new IllegalArgumentException("Empty WBI parameter name");
            if ("wts".equals(name) || "w_rid".equals(name)) return;
            sorted.put(name, FILTERED.matcher(value == null ? "" : value).replaceAll(""));
        });
        sorted.put("wts", Long.toString(unixSeconds));
        String digest = md5(query(sorted) + mixinKey(keys.imgKey(), keys.subKey()));
        var signed = new LinkedHashMap<String, String>(sorted);
        signed.put("w_rid", digest);
        return Collections.unmodifiableMap(signed);
    }

    static Map<String, String> parseQuery(String rawQuery) {
        var parameters = new TreeMap<String, String>();
        if (rawQuery == null || rawQuery.isEmpty()) return parameters;
        for (String pair : rawQuery.split("&")) {
            if (pair.isEmpty()) continue;
            int separator = pair.indexOf('=');
            String name = decode(separator < 0 ? pair : pair.substring(0, separator));
            String value = separator < 0 ? "" : decode(pair.substring(separator + 1));
            if (name.isEmpty()) throw new IllegalArgumentException("Empty WBI parameter name");
            parameters.put(name, value);
        }
        return parameters;
    }

    static String query(Map<String, String> parameters) {
        var result = new StringBuilder();
        parameters.forEach((name, value) -> {
            if (result.length() > 0) result.append('&');
            result.append(encode(name)).append('=').append(encode(value == null ? "" : value));
        });
        return result.toString();
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Invalid WBI query encoding", invalid);
        }
    }

    /** RFC 3986 encoding matches encodeURIComponent for the characters WBI uses. */
    private static String encode(String value) {
        var encoded = new StringBuilder();
        for (byte raw : value.getBytes(StandardCharsets.UTF_8)) {
            int current = raw & 0xff;
            if ((current >= 'a' && current <= 'z') || (current >= 'A' && current <= 'Z')
                    || (current >= '0' && current <= '9') || current == '-' || current == '.'
                    || current == '_' || current == '~') {
                encoded.append((char) current);
            } else {
                encoded.append('%').append(HEX_UPPER[current >> 4]).append(HEX_UPPER[current & 0x0f]);
            }
        }
        return encoded.toString();
    }

    private static String md5(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(value.getBytes(StandardCharsets.UTF_8));
            var result = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                result.append(HEX[(item >> 4) & 0x0f]).append(HEX[item & 0x0f]);
            }
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
