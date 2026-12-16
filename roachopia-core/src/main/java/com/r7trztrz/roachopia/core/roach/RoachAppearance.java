package com.r7trztrz.roachopia.core.roach;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Identifies the artwork pack for each independently selectable body part.
 * IDs are logical names, never file paths.
 *
 * @author Simon Tian
 */
public record RoachAppearance(String headId, String bodyId, String wingsId, String legsId) {
    private static final Pattern PACK_ID = Pattern.compile("[a-z0-9][a-z0-9-]*:[a-z0-9][a-z0-9-]*");
    private static final String COMMON = "roachopia:common";
    public static final RoachAppearance DEFAULT = new RoachAppearance(COMMON, COMMON, COMMON, COMMON);

    public RoachAppearance {
        validate("headId", headId);
        validate("bodyId", bodyId);
        validate("wingsId", wingsId);
        validate("legsId", legsId);
    }

    private static void validate(String name, String id) {
        Objects.requireNonNull(id, name);
        if (!PACK_ID.matcher(id).matches()) {
            throw new IllegalArgumentException(name + " must be a namespaced pack ID: " + id);
        }
    }
}
