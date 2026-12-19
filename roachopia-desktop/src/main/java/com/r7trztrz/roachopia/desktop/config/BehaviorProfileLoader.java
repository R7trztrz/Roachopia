package com.r7trztrz.roachopia.desktop.config;

import com.r7trztrz.roachopia.core.behavior.BehaviorProfile;

import java.io.IOException;

/**
 * Resolves the common behavior independently of visual packs and JavaFX images.
 *
 * @author Simon Tian
 */
public final class BehaviorProfileLoader {
    static final String COMMON = "/config/roaches/common/behavior.json";

    private BehaviorProfileLoader() {
    }

    public static BehaviorProfile loadCommon() throws IOException {
        return JsonConfig.read(BehaviorProfileLoader.class::getResourceAsStream, COMMON, BehaviorProfile.class);
    }
}
