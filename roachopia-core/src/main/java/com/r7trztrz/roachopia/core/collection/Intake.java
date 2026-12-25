package com.r7trztrz.roachopia.core.collection;

import com.r7trztrz.roachopia.core.entity.Corpse;
import com.r7trztrz.roachopia.core.tool.ToolId;

/**
 * Visual notification of an already completed transfer into a vacuum.
 *
 * @author Simon Tian
 */
public record Intake(ToolId tool, Corpse corpse, double x, double y, double timeSeconds) {
}
