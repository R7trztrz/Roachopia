package com.r7trztrz.roachopia.core.entity;

import java.util.UUID;

/**
 * Exposes identity and position in logical game-world coordinates.
 *
 * @author Simon Tian
 */
public interface WorldEntity {
    UUID id();

    double x();

    double y();
}
