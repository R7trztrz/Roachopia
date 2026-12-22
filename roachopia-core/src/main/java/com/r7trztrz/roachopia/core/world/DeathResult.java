package com.r7trztrz.roachopia.core.world;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.entity.Stain;

import java.util.Objects;
import java.util.Optional;

/**
 * The ground entities created by one successful kill, in world coordinates.
 *
 * @author Simon Tian
 */
public record DeathResult(Corpse corpse, Optional<Stain> stain) {
    public DeathResult {
        Objects.requireNonNull(corpse, "corpse");
        Objects.requireNonNull(stain, "stain");
        if (corpse.splattered() != stain.isPresent()) {
            throw new IllegalArgumentException("Stain presence must match the resolved kill");
        }
    }
}
